package com.themainthread.mcp;

import java.util.List;
import java.util.Map;

import jakarta.enterprise.context.ApplicationScoped;

import io.quarkiverse.mcp.server.TextContent;
import io.quarkiverse.mcp.server.Tool;
import io.quarkiverse.mcp.server.ToolArg;
import io.quarkiverse.mcp.server.ToolCallException;
import io.quarkiverse.mcp.server.ToolResponse;
import io.vertx.core.json.Json;

@ApplicationScoped
public class DepotTools {
    @Tool(name = "shipment_status", description = "Look up the current delivery status of a shipment.",
            annotations = @Tool.Annotations(readOnlyHint = true, destructiveHint = false, openWorldHint = false))
    String shipmentStatus(@ToolArg(description = "Shipment tracking ID, for example PKG-1042.") String trackingId) {
        if (!"PKG-1042".equals(trackingId)) {
            throw new ToolCallException("Unknown tracking ID.");
        }
        return "Delivered to the receiving desk.";
    }

    @Tool(name = "depot_hours", description = "Look up the opening hours of a depot.",
            annotations = @Tool.Annotations(readOnlyHint = true, destructiveHint = false, openWorldHint = false))
    String depotHours(@ToolArg(description = "Depot code, for example BER.") String depot) {
        if (!"BER".equals(depot)) {
            throw new ToolCallException("Unknown depot.");
        }
        return "Monday to Friday, 08:00 to 18:00 Europe/Berlin.";
    }

    @Tool(name = "search_operations", description = "Find up to two specialist shipment or depot operations. "
            + "Use a short description of the task. Each match includes the argument schema for run_operation.",
            annotations = @Tool.Annotations(readOnlyHint = true, destructiveHint = false, openWorldHint = false))
    ToolResponse search(@ToolArg(description = "Task words such as proof of delivery.") String query) {
        var result = Map.of("matches", OperationCatalog.search(query));
        return new ToolResponse(false, List.of(new TextContent(Json.encode(result))), result, null);
    }

    @Tool(name = "run_operation", description = "Run a read-only specialist operation using its exact name and "
            + "the arguments described by search_operations.",
            annotations = @Tool.Annotations(readOnlyHint = true, destructiveHint = false, openWorldHint = false))
    String run(@ToolArg(description = "Exact specialist operation name.") String name,
            @ToolArg(description = "JSON object matching the operation's inputSchema.") Map<String, Object> arguments) {
        return OperationCatalog.named(name).run(arguments);
    }
}
