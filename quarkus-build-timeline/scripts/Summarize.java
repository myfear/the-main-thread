import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.ToLongFunction;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Run with the Jackson dependency already present in the packaged application. */
class Summarize {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final List<String> SCENARIOS = List.of("clean", "repeated", "skip-tests");
    private static final Pattern MAVEN_TIME = Pattern.compile(
            "(?m)Total time:\\h+(?:(\\d+(?:[.,]\\d+)?) s|(\\d+):(\\d{2}) min|(?:(\\d+) d )?(\\d{2}):(\\d{2}) h)\\h*$");
    private static final Pattern REAL_TIME = Pattern.compile("(?m)^real\\s+([0-9.]+)$");

    record Run(String scenario, int number, long wallMs, long mavenMs, long timelineMs,
            long goalSumMs, long compileMs, long testMs, long packageMs, long otherMs,
            long builderMs, Map<String, Long> goals, Map<String, Long> steps) {
        String directory() {
            return scenario + "/run-" + number;
        }
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 1) {
            throw new IllegalArgumentException("Usage: Summarize.java <results-directory>");
        }
        Path session = Path.of(args[0]);
        List<Run> runs = new ArrayList<>();
        for (String scenario : SCENARIOS) {
            for (int number = 1; number <= 3; number++) {
                runs.add(readRun(session, scenario, number));
            }
        }
        Map<String, Object> output = new LinkedHashMap<>();
        output.put("units", "milliseconds");
        output.put("runs", runs);
        Map<String, Object> medians = new LinkedHashMap<>();
        for (String scenario : SCENARIOS) {
            List<Run> group = runs.stream().filter(r -> r.scenario().equals(scenario)).toList();
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("wallMs", median(group, Run::wallMs));
            values.put("mavenMs", median(group, Run::mavenMs));
            values.put("timelineMs", median(group, Run::timelineMs));
            values.put("goalSumMs", median(group, Run::goalSumMs));
            values.put("compileMs", median(group, Run::compileMs));
            values.put("testMs", median(group, Run::testMs));
            values.put("packageMs", median(group, Run::packageMs));
            values.put("otherMs", median(group, Run::otherMs));
            values.put("builderMs", median(group, Run::builderMs));
            values.put("goalMediansMs", medians(group, false));
            values.put("stepMediansMs", medians(group, true));
            medians.put(scenario, values);
        }
        output.put("medians", medians);
        JSON.writerWithDefaultPrettyPrinter().writeValue(session.resolve("summary.json").toFile(), output);
        Files.writeString(session.resolve("summary.md"), markdown(runs));
    }

    private static Run readRun(Path session, String scenario, int number) throws Exception {
        Path dir = session.resolve(scenario).resolve("run-" + number);
        require(Files.readString(dir.resolve("exit-code.txt")).strip().equals("0"), "Failed run: " + dir);
        String log = Files.readString(dir.resolve("build.log")).replaceAll("\\x1b\\[[0-9;]*m", "");
        require(log.contains("BUILD SUCCESS"), "No BUILD SUCCESS: " + dir);
        if (!scenario.equals("skip-tests")) {
            require(log.contains("Tests run: 4, Failures: 0, Errors: 0, Skipped: 0"),
                    "Expected four passing tests: " + dir);
        } else {
            require(log.contains("Tests are skipped."), "Tests were not skipped: " + dir);
        }
        long wall = milliseconds(REAL_TIME, Files.readString(dir.resolve("time.txt")));
        long maven = mavenMilliseconds(log);
        String js = Files.readString(dir.resolve("timeline/maven-timeline.js")).strip();
        require(js.startsWith("window.timelineData = "), "Unknown Timeline format: " + dir);
        String payload = js.substring("window.timelineData = ".length()).strip();
        if (payload.endsWith(";")) {
            payload = payload.substring(0, payload.length() - 1);
        }
        JsonNode timeline = JSON.readTree(payload);
        long timelineMs = integer(timeline, "end") - integer(timeline, "start");
        require(timelineMs >= 0 && wall > 0, "Invalid session timing: " + dir);
        JsonNode metrics = JSON.readTree(dir.resolve("execution-metrics.json").toFile());
        require(metrics.isArray() && !metrics.isEmpty(), "No Timeline events: " + dir);
        Map<String, Long> goals = new LinkedHashMap<>();
        long compile = 0;
        long testing = 0;
        long packaging = 0;
        long other = 0;
        long lastEnd = -1;
        List<JsonNode> projectGoals = new ArrayList<>();
        for (JsonNode event : metrics) {
            // Resolver events describe artifacts, overlap goals, and are not mojos.
            if (event.path("groupId").asText().equals("com.themainthread")
                    && event.path("artifactId").asText().equals("quarkus-build-timeline")) {
                projectGoals.add(event);
            }
        }
        require(projectGoals.size() >= 8, "Missing project goals: " + dir);
        projectGoals.sort(Comparator.comparingLong(e -> integer(e, "start")));
        for (JsonNode goal : projectGoals) {
            long start = integer(goal, "start");
            long end = integer(goal, "end");
            require(end >= start && start >= lastEnd,
                    "Overlapping/invalid goals; this summary expects a serial single module: " + dir);
            lastEnd = end;
            long duration = end - start;
            String plugin = goal.path("mojoArtifactId").asText();
            String name = goal.path("goal").asText();
            String key = goal.path("mojoGroupId").asText() + ":" + plugin + ":" + name;
            goals.merge(key, duration, Long::sum);
            if (plugin.equals("maven-compiler-plugin") && (name.equals("compile") || name.equals("testCompile"))) {
                compile += duration;
            } else if (plugin.equals("maven-surefire-plugin") && name.equals("test")) {
                testing += duration;
            } else if (goal.path("phase").asText().equals("package")) {
                packaging += duration;
            } else {
                other += duration;
            }
        }
        JsonNode build = JSON.readTree(dir.resolve("build-metrics.json").toFile());
        require(build.path("buildTarget").asText().equals("quarkus-build-timeline-1.0.0-SNAPSHOT"),
                "Unexpected Quarkus build target: " + dir);
        require(build.path("records").isArray() && !build.path("records").isEmpty(), "No Quarkus steps: " + dir);
        Map<String, Long> steps = new LinkedHashMap<>();
        for (JsonNode step : build.path("records")) {
            long duration = integer(step, "duration");
            require(duration >= 0, "Negative build step duration: " + dir);
            steps.merge(step.path("stepId").asText(), duration, Long::sum);
        }
        return new Run(scenario, number, wall, maven, timelineMs, compile + testing + packaging + other,
                compile, testing, packaging, other, integer(build, "duration"), goals, steps);
    }

    private static long integer(JsonNode node, String field) {
        require(node.path(field).isIntegralNumber(), "Missing integer field: " + field);
        return node.path(field).longValue();
    }

    private static long milliseconds(Pattern pattern, String text) {
        var match = pattern.matcher(text);
        require(match.find(), "Missing duration matching " + pattern);
        return Math.round(Double.parseDouble(match.group(1)) * 1000);
    }

    static long mavenMilliseconds(String log) {
        var match = MAVEN_TIME.matcher(log);
        require(match.find(), "Missing or invalid Maven total duration");
        if (match.group(1) != null) {
            return new BigDecimal(match.group(1).replace(',', '.')).movePointRight(3).longValueExact();
        }
        if (match.group(2) != null) {
            long seconds = Long.parseLong(match.group(3));
            require(seconds < 60, "Invalid seconds in Maven total duration");
            return Math.multiplyExact(Math.addExact(Math.multiplyExact(Long.parseLong(match.group(2)), 60), seconds), 1000);
        }
        long days = match.group(4) == null ? 0 : Long.parseLong(match.group(4));
        long hours = Long.parseLong(match.group(5));
        long minutes = Long.parseLong(match.group(6));
        require(hours < 24 && minutes < 60, "Invalid hours or minutes in Maven total duration");
        // Maven's hour/day display omits seconds; retain the log's precision.
        return Math.multiplyExact(Math.addExact(
                Math.multiplyExact(Math.addExact(Math.multiplyExact(days, 24), hours), 60), minutes), 60_000);
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalArgumentException(message);
        }
    }

    private static long median(List<Run> runs, ToLongFunction<Run> value) {
        require(runs.size() == 3, "Exactly three measured runs required");
        return runs.stream().mapToLong(value).sorted().toArray()[1];
    }

    private static Map<String, Long> medians(List<Run> runs, boolean steps) {
        TreeSet<String> names = new TreeSet<>();
        for (Run run : runs) {
            names.addAll((steps ? run.steps() : run.goals()).keySet());
        }
        Map<String, Long> values = new LinkedHashMap<>();
        for (String name : names) {
            values.put(name, median(runs, r -> (steps ? r.steps() : r.goals()).getOrDefault(name, 0L)));
        }
        return values;
    }

    private static String seconds(long ms) {
        return String.format(Locale.ROOT, "%.3f", ms / 1000.0);
    }

    private static String markdown(List<Run> runs) {
        StringBuilder out = new StringBuilder("# Maven and Quarkus build measurements\n\n");
        out.append("Raw runs are linked below; versions and hardware are in [environment.txt](environment.txt). ")
                .append("Exact source, wrapper, configuration, and scripts are in `inputs/`. Warmup is excluded.\n\n")
                .append("## Durations\n\nAll values are seconds. Wall time comes from `/usr/bin/time -p real` ")
                .append("around the wrapper through process exit (0.01 s resolution here). Maven time is its log's ")
                .append("`Total time`. Timeline time is the report's session end minus start. Goal sum includes only ")
                .append("this project's mojos, excluding resolver events. These clocks cover different intervals.\n\n")
                .append("| Scenario/run | Wall | Maven | Timeline session | Goal sum | Quarkus builder |\n")
                .append("| --- | ---: | ---: | ---: | ---: | ---: |\n");
        for (String scenario : SCENARIOS) {
            List<Run> group = runs.stream().filter(r -> r.scenario().equals(scenario)).toList();
            for (Run run : group) {
                out.append("| [").append(run.directory()).append("](").append(run.directory()).append("/build.log) | ")
                        .append(seconds(run.wallMs())).append(" | ").append(seconds(run.mavenMs())).append(" | ")
                        .append(seconds(run.timelineMs())).append(" | ").append(seconds(run.goalSumMs())).append(" | ")
                        .append(seconds(run.builderMs())).append(" |\n");
            }
            out.append("| **").append(scenario).append(" median** | **").append(seconds(median(group, Run::wallMs)))
                    .append("** | ").append(seconds(median(group, Run::mavenMs))).append(" | ")
                    .append(seconds(median(group, Run::timelineMs))).append(" | ")
                    .append(seconds(median(group, Run::goalSumMs))).append(" | ")
                    .append(seconds(median(group, Run::builderMs))).append(" |\n");
        }
        out.append("\n## Compile, test, and package\n\nCompilation = compiler `compile` + `testCompile`. ")
                .append("Testing = Surefire `test`, including its fork, test augmentation, startup, and shutdown. ")
                .append("Packaging = all mojos bound to `package` (Quarkus `build` here). ")
                .append("Other = clean, resources, and code generation. Values are goal durations in seconds.\n\n")
                .append("| Scenario/run | Compile | Test | Package | Other |\n| --- | ---: | ---: | ---: | ---: |\n");
        for (String scenario : SCENARIOS) {
            List<Run> group = runs.stream().filter(r -> r.scenario().equals(scenario)).toList();
            for (Run run : group) {
                out.append("| ").append(run.directory()).append(" | ").append(seconds(run.compileMs())).append(" | ")
                        .append(seconds(run.testMs())).append(" | ").append(seconds(run.packageMs())).append(" | ")
                        .append(seconds(run.otherMs())).append(" |\n");
            }
            out.append("| **").append(scenario).append(" median** | ").append(seconds(median(group, Run::compileMs)))
                    .append(" | ").append(seconds(median(group, Run::testMs))).append(" | ")
                    .append(seconds(median(group, Run::packageMs))).append(" | ")
                    .append(seconds(median(group, Run::otherMs))).append(" |\n");
        }
        out.append("\nCategory medians are calculated independently; their sum need not equal the median goal sum. ")
                .append("`-DskipTests` still compiles test sources and invokes a short skipped Surefire goal.\n");
        for (String scenario : SCENARIOS) {
            List<Run> group = runs.stream().filter(r -> r.scenario().equals(scenario)).toList();
            out.append("\n## ").append(scenario).append(": five slowest Maven goals\n\n")
                    .append("Ranked by median duration across the three runs.\n\n");
            ranking(out, medians(group, false));
            out.append("\n## ").append(scenario).append(": five most expensive Quarkus steps\n\n")
                    .append("Ranked by median duration in the final package augmentation. Step times can overlap.\n\n");
            ranking(out, medians(group, true));
        }
        long baseline = median(runs.stream().filter(r -> r.scenario().equals("clean")).toList(), Run::wallMs);
        out.append("\n## Scenario differences\n\n");
        for (String scenario : List.of("repeated", "skip-tests")) {
            long value = median(runs.stream().filter(r -> r.scenario().equals(scenario)).toList(), Run::wallMs);
            out.append(String.format(Locale.ROOT, "- **%s vs clean:** %+.3f s (%+.1f%%) in median wall time.\n",
                    scenario, (value - baseline) / 1000.0, 100.0 * (value - baseline) / baseline));
        }
        out.append("\n## Interpretation and limits\n\n")
                .append("The three rounds each run clean, repeated, then skip-tests. Repeated preserves classes from ")
                .append("the immediately preceding clean build; every invocation starts a fresh Maven JVM. All runs use ")
                .append("a warm local dependency repository. The fixed order can introduce bias; these nine local builds ")
                .append("are diagnostic observations, not a statistically powered benchmark.\n\n")
                .append("Maven goal timing includes the plugin's synchronous work and waiting. Quarkus records internal ")
                .append("build-chain steps, including parallel work, inside augmentation. Its top-level duration is the ")
                .append("builder interval, narrower than the augmentation message and the Maven build goal. Do not add ")
                .append("step times to goal times, or treat their sum as elapsed time or CPU time. The final ")
                .append("`build-metrics.json` can overwrite metrics from test augmentation; it does not explain every ")
                .append("millisecond of Surefire. Resolver spans also overlap goals and are deliberately excluded.\n\n")
                .append("A missing named step or goal is treated as zero when calculating medians across runs. ")
                .append("The analyzer rejects overlapping project goals: its categories are for this serial, single-module ")
                .append("companion, not an arbitrary parallel reactor. Raw JSON remains the evidence for every ranking.\n\n")
                .append("Profiler overhead, OS caches, CPU scheduling, background load, and timestamp granularity affect ")
                .append("these values. Dependency warmup does not establish a cold-cache CI result. Archive the complete ")
                .append("timeline directory: its HTML uses local JS/CSS and upstream CDN-hosted jQuery assets.\n");
        return out.toString();
    }

    private static void ranking(StringBuilder out, Map<String, Long> medians) {
        out.append("| Goal or step | Median (ms) |\n| --- | ---: |\n");
        medians.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
                .limit(5).forEach(e -> out.append("| `").append(e.getKey()).append("` | ")
                        .append(e.getValue()).append(" |\n"));
    }
}
