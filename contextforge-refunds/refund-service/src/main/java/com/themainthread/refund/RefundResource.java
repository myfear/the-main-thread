package com.themainthread.refund;

import java.sql.SQLException;
import java.util.Map;
import java.util.Set;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import org.jboss.resteasy.reactive.server.ServerExceptionMapper;

import tools.jackson.databind.JsonNode;

@Path("/")
@Produces(MediaType.APPLICATION_JSON)
public class RefundResource {
    private final RefundLedger ledger;

    RefundResource(RefundLedger ledger) {
        this.ledger = ledger;
    }

    @GET
    @Path("orders/{orderId}")
    public RefundLedger.Order order(@PathParam("orderId") String orderId) throws SQLException {
        return ledger.getOrder(orderId);
    }

    @POST
    @Path("refunds/calculate")
    @Consumes(MediaType.APPLICATION_JSON)
    public RefundLedger.Result calculate(JsonNode input) throws SQLException {
        checkFields(input, Set.of("orderId", "amountCents"));
        return ledger.calculate(orderId(input), amount(input));
    }

    @POST
    @Path("refunds/issue")
    @Consumes(MediaType.APPLICATION_JSON)
    public RefundLedger.Result issue(JsonNode input) throws SQLException {
        checkFields(input, Set.of("orderId", "amountCents", "requestId"));
        String requestId = input.path("requestId").stringValue("");
        if (requestId.isBlank()) {
            throw new RefundLedger.Rejected(400, "INVALID_REQUEST_ID");
        }
        return ledger.issue(orderId(input), amount(input), requestId);
    }

    private void checkFields(JsonNode input, Set<String> allowed) {
        if (input == null || !input.isObject() || !allowed.containsAll(input.propertyNames())) {
            throw new RefundLedger.Rejected(400, "INVALID_BODY");
        }
    }

    private String orderId(JsonNode input) {
        String id = input.path("orderId").stringValue("");
        if (id.isBlank()) {
            throw new RefundLedger.Rejected(400, "INVALID_ORDER_ID");
        }
        return id;
    }

    private int amount(JsonNode input) {
        JsonNode value = input.path("amountCents");
        if (!value.isIntegralNumber() || !value.canConvertToInt()) {
            throw new RefundLedger.Rejected(400, "INVALID_AMOUNT");
        }
        return value.intValue();
    }

    @ServerExceptionMapper
    Response rejected(RefundLedger.Rejected failure) {
        return Response.status(failure.status).entity(Map.of("error", failure.getMessage())).build();
    }
}
