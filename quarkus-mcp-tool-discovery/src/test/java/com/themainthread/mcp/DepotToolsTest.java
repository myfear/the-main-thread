package com.themainthread.mcp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;

@QuarkusTest
public class DepotToolsTest {
    private static final String VERSION = "2026-07-28";
    private static final HttpClient CLIENT = HttpClient.newHttpClient();

    @TestHTTPResource("/mcp")
    URI endpoint;

    @Test
    void listStaysStableAcrossSearchAndInvocation() throws Exception {
        JsonArray initial = request("tools/list", new JsonObject()).getJsonObject("result").getJsonArray("tools");
        assertEquals(List.of("depot_hours", "run_operation", "search_operations", "shipment_status"),
                initial.stream().map(tool -> ((JsonObject) tool).getString("name")).sorted().toList());
        for (int i = 0; i < initial.size(); i++) {
            JsonObject hints = initial.getJsonObject(i).getJsonObject("annotations");
            assertTrue(hints.getBoolean("readOnlyHint"));
            assertFalse(hints.getBoolean("destructiveHint"));
            assertFalse(hints.getBoolean("openWorldHint"));
        }

        JsonArray matches = search("proof of delivery");
        assertEquals(1, matches.size());
        JsonObject match = matches.getJsonObject(0);
        assertEquals("delivery_proof", match.getString("name"));
        JsonObject schema = match.getJsonObject("inputSchema");
        assertEquals(List.of("trackingId"), schema.getJsonArray("required").getList());
        assertEquals("string", schema.getJsonObject("properties").getJsonObject("trackingId").getString("type"));
        assertFalse(schema.getBoolean("additionalProperties"));

        assertEquals("Signed for at the receiving desk by J. Weber.",
                text(run(match.getString("name"), Map.of("trackingId", "PKG-1042"))));
        assertEquals(initial, request("tools/list", new JsonObject()).getJsonObject("result").getJsonArray("tools"));
        JsonObject direct = request("tools/call", new JsonObject().put("name", "delivery_proof")
                .put("arguments", new JsonObject().put("trackingId", "PKG-1042")));
        assertEquals(-32602, direct.getJsonObject("error").getInteger("code"));
    }

    @Test
    void commonTasksTakeOneCall() throws Exception {
        assertEquals("Delivered to the receiving desk.", text(call("shipment_status", Map.of("trackingId", "PKG-1042"))));
        assertTrue(text(call("depot_hours", Map.of("depot", "BER"))).contains("08:00"));
        assertTrue(call("shipment_status", Map.of("trackingId", "missing")).getBoolean("isError"));
    }

    @Test
    void searchIsBoundedAndDeterministic() throws Exception {
        JsonArray matches = search("TRACKINGID trackingId");
        assertEquals(List.of("customs_hold", "delivery_proof"),
                matches.stream().map(match -> ((JsonObject) match).getString("name")).toList());
        assertEquals(0, search("astronomy").size());
        assertTrue(call("search_operations", Map.of("query", "  ")).getBoolean("isError"));
        assertTrue(call("search_operations", Map.of("query", "x".repeat(161))).getBoolean("isError"));
    }

    @Test
    void invocationChecksTheOperationAndItsInput() throws Exception {
        assertTrue(run("remove_shipment", Map.of("trackingId", "PKG-1042")).getBoolean("isError"));
        assertTrue(run("shipment_status", Map.of("trackingId", "PKG-1042")).getBoolean("isError"));
        assertTrue(run("delivery_proof", Map.of()).getBoolean("isError"));
        assertTrue(run("delivery_proof", Map.of("trackingId", 42)).getBoolean("isError"));
        assertTrue(run("delivery_proof", Map.of("trackingId", "PKG-1042", "extra", true)).getBoolean("isError"));
        assertTrue(run("delivery_proof", Map.of("trackingId", "unknown")).getBoolean("isError"));
        assertTrue(text(run("depot_cutoff", Map.of("depot", "BER"))).contains("17:00"));
        assertTrue(text(run("customs_hold", Map.of("trackingId", "PKG-1042"))).contains("Released"));
        assertTrue(text(run("temperature_history", Map.of("trackingId", "PKG-1042"))).contains("Celsius"));
    }

    private JsonArray search(String query) throws Exception {
        return call("search_operations", Map.of("query", query)).getJsonObject("structuredContent").getJsonArray("matches");
    }

    private JsonObject run(String name, Map<String, Object> arguments) throws Exception {
        return call("run_operation", Map.of("name", name, "arguments", arguments));
    }

    private JsonObject call(String name, Map<String, Object> arguments) throws Exception {
        return request("tools/call", new JsonObject().put("name", name).put("arguments", new JsonObject(arguments)))
                .getJsonObject("result");
    }

    private static String text(JsonObject result) {
        assertFalse(result.getBoolean("isError", false), result::encode);
        return result.getJsonArray("content").getJsonObject(0).getString("text");
    }

    private JsonObject request(String method, JsonObject params) throws Exception {
        params.put("_meta", new JsonObject().put("io.modelcontextprotocol/protocolVersion", VERSION)
                .put("io.modelcontextprotocol/clientCapabilities", new JsonObject())
                .put("io.modelcontextprotocol/clientInfo", new JsonObject().put("name", "depot-test").put("version", "1")));
        JsonObject body = new JsonObject().put("jsonrpc", "2.0").put("id", 1).put("method", method).put("params", params);
        var request = HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json").header("Accept", "application/json, text/event-stream")
                .header("MCP-Protocol-Version", VERSION).header("Mcp-Method", method)
                .POST(HttpRequest.BodyPublishers.ofString(body.encode()));
        if (params.containsKey("name")) {
            request.header("Mcp-Name", params.getString("name"));
        }
        var response = CLIENT.send(request.build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(200, response.statusCode(), response::body);
        return new JsonObject(response.body());
    }
}
