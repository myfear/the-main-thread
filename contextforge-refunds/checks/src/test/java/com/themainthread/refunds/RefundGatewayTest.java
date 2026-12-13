package com.themainthread.refunds;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

class RefundGatewayTest {
    private static final String GATEWAY = "http://127.0.0.1:4455";
    private static final String EVIDENCE = "http://127.0.0.1:8096/evidence";
    private static final String VERSION = "2025-11-25";
    private static final String ISSUE = "issuerefund";
    private static final String CALCULATE = "calculaterefund";
    private static final String GET = "getorder";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(4)).build();
    private final List<Observation> observations = new ArrayList<>();
    private int sequence;
    private String reviewer;
    private String operator;

    record Reply(int httpStatus, JsonNode body) {
    }

    record Observation(String scenario, String user, String operation, String tool, JsonNode arguments,
            Reply gateway, List<JsonNode> backendRequests, int refundsAdded) {
    }

    @Test
    void comparePreviewsAndCalls() throws Exception {
        Properties credentials = new Properties();
        try (var input = Files.newInputStream(Path.of("../.env"))) {
            credentials.load(input);
        }
        reviewer = login("reviewer", credentials.getProperty("REVIEWER_PASSWORD"));
        operator = login("operator", credentials.getProperty("OPERATOR_PASSWORD"));
        checkPermissions(reviewer, true, false);
        checkPermissions(operator, false, true);
        initialize(reviewer);
        JsonNode tools = initialize(operator);
        assertEquals(Set.of(GET, CALCULATE, ISSUE), tools.values().stream()
                .map(tool -> tool.required("name").asString()).collect(Collectors.toSet()));
        assertEquals(0, evidence().required("refunds").size(), "Restart the demo backend before this run");

        ObjectNode refund = issue("ORD-100", 1200, "rf-001");
        checkPermissionsAtDispatch(refund);
        checkSchema(refund);
        checkBusinessRules();

        // A 4000-cent request fits the starting balance. Preview cannot reserve it.
        ObjectNode order = JSON.createObjectNode().put("orderId", "ORD-100");
        ObjectNode stale = issue("ORD-100", 4000, "rf-later");
        ObjectNode quote = order.deepCopy().put("amountCents", 4000);
        success("initial balance", GET, order, "PAID", 5000, 0);
        success("calculate only", CALCULATE, quote, "CALCULATED", 1000, 0);
        preview("before balance change", ISSUE, stale, true);
        JsonNode receipt = success("issue once", ISSUE, refund, "ISSUED", 3800, 1);
        assertEquals(receipt, success("same request again", ISSUE, refund, "ISSUED", 3800, 0));
        reject("same key, different amount", issue("ORD-100", 1300, "rf-001"), 409, "REQUEST_ID_CONFLICT");
        reject("after balance change", stale, 409, "EXCEEDS_BALANCE");
        success("final balance", GET, order, "PAID", 3800, 0);

        JsonNode last = evidence();
        assertEquals(1, last.required("refunds").size());
        assertEquals(receipt, last.requiredAt("/refunds/0"));
        assertEquals(observations.stream().mapToInt(row -> row.backendRequests().size()).sum(),
                last.required("requests").size(), "Unexpected traffic outside the observed calls");
        JSON.writerWithDefaultPrettyPrinter().writeValue(Path.of("target/refund-run.json").toFile(),
                Map.of("tools", tools, "observations", observations, "evidence", last));
    }

    private void checkPermissionsAtDispatch(ObjectNode refund) throws Exception {
        Reply denied = observe("reviewer cannot execute", false, reviewer, ISSUE, refund, 0, 0);
        assertEquals(200, denied.httpStatus());
        assertEquals("Access denied", denied.body().requiredAt("/error/message").asString());
        Reply forbidden = observe("operator cannot preview", true, operator, ISSUE, refund, 0, 0);
        assertEquals(403, forbidden.httpStatus());
        assertEquals("Access denied", forbidden.body().required("detail").asString());
        assertEquals(404, observe("unknown tool", true, reviewer, "unknownrefund", refund, 0, 0).httpStatus());
    }

    private void checkSchema(ObjectNode refund) throws Exception {
        ObjectNode missing = refund.deepCopy();
        missing.remove("requestId");
        invalid("missing request ID", missing);
        invalid("wrong type", refund.deepCopy().put("amountCents", "1200"));
        invalid("fractional cents", refund.deepCopy().put("amountCents", 1.5));
        invalid("below minimum", refund.deepCopy().put("amountCents", 0));
        invalid("bad order format", refund.deepCopy().put("orderId", "ABC"));
        invalid("empty request ID", refund.deepCopy().put("requestId", ""));
        invalid("request ID too long", refund.deepCopy().put("requestId", "x".repeat(65)));
        invalid("unexpected field", refund.deepCopy().put("extra", true));
    }

    private void checkBusinessRules() throws Exception {
        reject("unknown order", issue("ORD-999", 100, "rf-missing"), 404, "ORDER_NOT_FOUND");
        reject("unpaid order", issue("ORD-200", 100, "rf-unpaid"), 409, "ORDER_NOT_PAID");
        reject("more than paid", issue("ORD-100", 6000, "rf-large"), 409, "EXCEEDS_BALANCE");
        reject("spaces pass minLength", issue("ORD-100", 100, "   "), 400, "INVALID_REQUEST_ID");
    }

    private ObjectNode issue(String orderId, int cents, String requestId) {
        return JSON.createObjectNode().put("orderId", orderId).put("amountCents", cents).put("requestId", requestId);
    }

    private void preview(String scenario, String tool, ObjectNode arguments, boolean valid) throws Exception {
        Reply reply = observe(scenario, true, reviewer, tool, arguments, 0, 0);
        assertEquals(200, reply.httpStatus());
        JsonNode body = reply.body();
        assertEquals(valid, body.required("validated").booleanValue(), body::toString);
        assertEquals(arguments, body.required("resolvedArguments"));
        assertEquals("local", body.requiredAt("/target/kind").asString());
        if (valid) {
            assertTrue(body.required("warnings").isEmpty());
        } else {
            assertEquals("invalid_arguments", body.requiredAt("/warnings/0/code").asString());
        }
    }

    private void invalid(String scenario, ObjectNode arguments) throws Exception {
        preview(scenario, ISSUE, arguments, false);
        JsonNode result = call(scenario, ISSUE, arguments, 0, 0);
        assertTrue(result.required("isError").booleanValue());
        assertTrue(result.requiredAt("/content/0/text").asString().contains("Invalid arguments"));
    }

    private void reject(String scenario, ObjectNode arguments, int status, String error) throws Exception {
        preview(scenario, ISSUE, arguments, true);
        JsonNode result = call(scenario, ISSUE, arguments, status, 0);
        assertTrue(result.required("isError").booleanValue());
        assertEquals(status, result.requiredAt("/structuredContent/status_code").intValue());
        assertEquals(error, result.requiredAt("/content/0/text").asString());
    }

    private JsonNode success(String scenario, String tool, ObjectNode arguments, String status,
            int remaining, int refunds) throws Exception {
        preview(scenario, tool, arguments, true);
        JsonNode result = call(scenario, tool, arguments, 200, refunds);
        assertFalse(result.required("isError").booleanValue());
        JsonNode value = JSON.readTree(result.requiredAt("/content/0/text").asString());
        assertEquals(status, value.required("status").asString());
        assertEquals(remaining, value.required("remainingCents").intValue());
        for (var field : arguments.properties()) {
            assertEquals(field.getValue(), value.required(field.getKey()));
        }
        return value;
    }

    private JsonNode call(String scenario, String tool, ObjectNode arguments, int status, int refunds) throws Exception {
        Reply reply = observe(scenario, false, operator, tool, arguments, status, refunds);
        assertEquals(200, reply.httpStatus());
        return reply.body().required("result");
    }

    // Each operation is bracketed by direct database snapshots. HTTP 200 alone proves nothing.
    private Reply observe(String scenario, boolean preview, String token, String tool, ObjectNode arguments,
            int status, int refunds) throws Exception {
        JsonNode before = evidence();
        Reply reply = preview
                ? send(GATEWAY + "/v1/tools/preview/" + tool, token, Map.of("arguments", arguments))
                : rpc(token, "tools/call", Map.of("name", tool, "arguments", arguments));
        JsonNode after = evidence();
        List<JsonNode> requests = after.required("requests").values().stream()
                .skip(before.required("requests").size()).toList();
        int added = after.required("refunds").size() - before.required("refunds").size();
        Observation observation = new Observation(scenario, token.equals(reviewer) ? "reviewer" : "operator",
                preview ? "preview" : "tools/call", tool, arguments, reply, requests, added);
        observations.add(observation);

        assertEquals(refunds, added, observation::toString);
        if (refunds == 0) {
            assertEquals(before.required("refunds"), after.required("refunds"));
        }
        if (status == 0) {
            assertEquals(before, after, observation::toString);
        } else {
            assertEquals(1, requests.size(), observation::toString);
            JsonNode request = requests.getFirst();
            assertEquals(status, request.required("status").intValue(), observation::toString);
            assertEquals(GET.equals(tool) ? "GET" : "POST", request.required("method").asString());
            String path = switch (tool) {
                case GET -> "/orders/" + arguments.required("orderId").asString();
                case CALCULATE -> "/refunds/calculate";
                case ISSUE -> "/refunds/issue";
                default -> throw new AssertionError(tool);
            };
            assertEquals(path, request.required("path").asString());
        }
        return reply;
    }

    private JsonNode evidence() throws Exception {
        Reply reply = send(EVIDENCE, null, null);
        assertEquals(200, reply.httpStatus());
        return reply.body();
    }

    private String login(String user, String password) throws Exception {
        Reply reply = send(GATEWAY + "/v1/auth/email/login", null,
                Map.of("email", user + "@example.com", "password", password));
        assertEquals(200, reply.httpStatus(), "Login for " + user);
        return reply.body().required("access_token").asString();
    }

    private void checkPermissions(String token, boolean preview, boolean execute) throws Exception {
        Reply reply = send(GATEWAY + "/v1/rbac/my/permissions", token, null);
        assertEquals(200, reply.httpStatus());
        var permissions = reply.body().values().stream().map(JsonNode::asString).toList();
        assertTrue(permissions.contains("tools.read"));
        assertEquals(preview, permissions.contains("tools.preview"));
        assertEquals(execute, permissions.contains("tools.execute"));
    }

    private JsonNode initialize(String token) throws Exception {
        Reply hello = rpc(token, "initialize", Map.of("protocolVersion", VERSION, "capabilities", Map.of(),
                "clientInfo", Map.of("name", "refund-checks", "version", "1.0")));
        assertEquals("1.1.3", hello.body().requiredAt("/result/serverInfo/version").asString());
        assertEquals(VERSION, hello.body().requiredAt("/result/protocolVersion").asString());
        Reply ack = send(GATEWAY + "/mcp/", token, Map.of("jsonrpc", "2.0", "method", "notifications/initialized"));
        assertEquals(202, ack.httpStatus());
        return rpc(token, "tools/list", Map.of()).body().requiredAt("/result/tools");
    }

    private Reply rpc(String token, String method, Map<String, ?> params) throws Exception {
        return send(GATEWAY + "/mcp/", token,
                Map.of("jsonrpc", "2.0", "id", ++sequence, "method", method, "params", params));
    }

    private Reply send(String url, String token, Object body) throws IOException, InterruptedException {
        var request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        if (url.endsWith("/mcp/")) {
            request.header("MCP-Protocol-Version", VERSION).header("Accept", "application/json, text/event-stream");
        }
        if (body != null) {
            request.header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)));
        }
        var response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        JsonNode payload = response.statusCode() == 202 ? JSON.nullNode() : JSON.readTree(response.body());
        return new Reply(response.statusCode(), payload);
    }
}
