//JAVA 25
//DEPS com.fasterxml.jackson.core:jackson-databind:2.21.2
//SOURCES ../.bob/hooks/MemoryHttp.java

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

import com.fasterxml.jackson.databind.JsonNode;

public class Demo {

    private static final String QUESTION = "How long do we give the catalog before trying again, and why? "
            + "Answer in one sentence using the project memory. Include the decision ID.";
    private static final String PARAPHRASE = "inventory lookup backoff";
    private static final String GROUPS = "read,edit,execute,browser,mcp,skill,todo,subagent,mode";

    public static void main(String[] args) throws Exception {
        String mode = args.length == 0 ? "local" : args[0];
        require(mode.equals("local") || mode.equals("bob"), "Usage: jbang scripts/Demo.java [local|bob]");
        var memory = new MemoryHttp();
        memory.call("GET", "/ready", null);
        String run = UUID.randomUUID().toString().substring(0, 8);
        String id = "catalog-retry-" + run;
        int delay = ThreadLocalRandom.current().nextInt(300, 490);
        String line = "DECISION " + id + " | Checkout retries catalog requests after " + delay
                + " milliseconds. The delay gives the upstream queue time to drain.";
        boolean live = mode.equals("bob");
        String captureSession = live ? recordAndRecall(memory, id, line, delay) : simulate(memory, run, id, line);

        memory.call("DELETE", "/" + id, null);
        require(status(memory, captureSession, "stop", line).equals("already-handled"),
                "A late Stop should leave the deletion in place");
        require(!has(recall(memory, "hybrid", QUESTION), id), "Forgotten ID returned by hybrid search");
        System.out.println();
        System.out.println("Forget check passed. " + id + " is absent from hybrid search after a late capture retry.");
    }

    private static String simulate(MemoryHttp memory, String run, String id, String line) throws Exception {
        require(status(memory, run, "mark", line).equals("marked"), "Could not mark the decision");
        require(status(memory, run, "compact", "Other summary text\n" + line).equals("saved"), "Capture failed");
        show(memory, "bm25", id, id, true);
        show(memory, "bm25", PARAPHRASE, id, false);
        show(memory, "knn", PARAPHRASE, id, true);
        show(memory, "hybrid", PARAPHRASE, id, true);
        return run;
    }

    private static void show(MemoryHttp memory, String mode, String query, String id, boolean expected) throws Exception {
        var hit = entry(recall(memory, mode, query), id);
        require((hit != null) == expected, "Unexpected " + mode + " result for " + query);
        System.out.println(mode + "  " + query);
        System.out.println(hit == null ? "  No match for " + id : "  " + hit.path("text").asText() + " [" + id + "]");
    }

    private static String recordAndRecall(MemoryHttp memory, String id, String line, int delay) throws Exception {
        require(System.getenv("BOB_API_KEY") != null, "Set BOB_API_KEY before starting Bob Shell");
        Path workspace = Files.createTempDirectory("project-memory-");
        Path trace = workspace.resolve("hook-status.txt");
        for (String file : new String[] { ".bob/settings.json", ".bob/hooks/BobMemory.java", ".bob/hooks/MemoryHttp.java" }) {
            Path target = workspace.resolve(file);
            Files.createDirectories(target.getParent());
            Files.copy(Path.of(file), target);
        }
        var warm = new ProcessBuilder("jbang", "--quiet", ".bob/hooks/BobMemory.java")
                .directory(workspace.toFile()).redirectError(ProcessBuilder.Redirect.INHERIT);
        warm.environment().remove("BOB_API_KEY");
        warm.environment().remove("BOBSHELL_API_KEY");
        Process compiler = warm.start();
        compiler.getOutputStream().close();
        require(compiler.waitFor(90, TimeUnit.SECONDS) && compiler.exitValue() == 0, "Could not warm the JBang hook");

        System.out.println("IBM Bob Shell | session 1");
        var first = bob(workspace, trace, line + "\nRepeat the first line verbatim on its own line. "
                + "Supply it as your final answer, without Markdown.");
        var exact = recall(memory, "bm25", id);
        require(has(exact, id), "Stop did not save the marked decision");
        System.out.println("Saved " + id + " through the Stop hook.");

        String prompt = QUESTION.replace(" Answer in one sentence", "\nAnswer in one sentence");
        System.out.println();
        System.out.println("IBM Bob Shell | session 2 (fresh)");
        System.out.println("> " + prompt);
        var second = bob(workspace, trace, prompt);
        require(!first.taskId().equals(second.taskId()), "Expected two fresh Bob task IDs");
        require(second.text().contains(Integer.toString(delay)) && second.text().contains(id)
                && second.text().toLowerCase(java.util.Locale.ROOT).contains("queue"), "Bob did not recall the saved decision");
        String events = Files.readString(trace);
        require(events.contains(first.taskId() + " Stop saved"), "Missing capture evidence");
        require(events.contains(second.taskId() + " SessionStart hits=0")
                && events.matches("(?s).*" + second.taskId() + " UserPromptSubmit hits=[1-3]\\b.*")
                && events.contains(second.taskId() + " Stop ignored"), "Missing prompt-time recall evidence");
        System.out.println(second.text().strip());
        return first.taskId();
    }

    private static BobResult bob(Path workspace, Path trace, String prompt) throws Exception {
        var command = new ProcessBuilder("bob", "run", "--workspace", workspace.toString(), "--trust",
                "--disable-mcp", "--disable-subagents", "--disable-tool-groups", GROUPS,
                "--max-turns", "3", "--max-cost", "0.5", "--format", "stream-json")
                .directory(workspace.toFile())
                .redirectError(ProcessBuilder.Redirect.DISCARD);
        command.environment().put("MEMORY_HOOK_TRACE", trace.toString());
        command.environment().remove("BOBSHELL_API_KEY");
        Path stdout = Files.createTempFile("bob-memory-output-", ".jsonl");
        var response = new StringBuilder();
        JsonNode result = null;
        try {
            Process process = command.redirectOutput(stdout.toFile()).start();
            try (var input = process.getOutputStream()) {
                input.write(prompt.getBytes(StandardCharsets.UTF_8));
            }
            if (!process.waitFor(120, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                process.waitFor();
                throw new IllegalStateException("Bob Shell timed out");
            }
            require(process.exitValue() == 0, "Bob Shell exited with status " + process.exitValue()
                    + ". Check authentication and license setup in the README.");
            try (var lines = Files.lines(stdout, StandardCharsets.UTF_8)) {
                for (String line : (Iterable<String>) lines::iterator) {
                    if (!line.startsWith("{")) {
                        continue;
                    }
                    var event = MemoryHttp.JSON.readTree(line);
                    if (event.path("type").asText().equals("message") && event.path("role").asText().equals("assistant")) {
                        response.append(event.path("content").asText());
                    }
                    if (event.path("type").asText().equals("result")) {
                        result = event;
                    }
                }
            }
        } finally {
            Files.deleteIfExists(stdout);
        }
        require(result != null && result.path("status").asText().equals("success"), "Bob Shell did not complete");
        var stats = result.path("stats");
        String taskId = stats.path("task_id").asText();
        require(taskId.matches("[A-Za-z0-9_.:-]{1,128}") && stats.path("tool_calls").asInt(-1) == 0,
                "Expected a task ID and zero tool calls");
        return new BobResult(taskId, response.toString());
    }

    private static JsonNode recall(MemoryHttp memory, String mode, String query) throws Exception {
        return memory.call("POST", "/recall", Map.of("mode", mode, "query", query));
    }

    private static String status(MemoryHttp memory, String session, String stage, String line) throws Exception {
        return memory.call("POST", "/capture", Map.of("sessionId", session, "stage", stage, "text", line))
                .path("status").asText();
    }

    private static boolean has(JsonNode hits, String id) {
        return entry(hits, id) != null;
    }

    private static JsonNode entry(JsonNode hits, String id) {
        for (JsonNode hit : hits) {
            if (hit.path("id").asText().equals(id)) {
                return hit;
            }
        }
        return null;
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException(message);
        }
    }

    private record BobResult(String taskId, String text) {
    }
}
