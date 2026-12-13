package com.themainthread.refund;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import javax.sql.DataSource;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.core.MediaType;

import org.jboss.resteasy.reactive.server.ServerResponseFilter;

@Path("/evidence")
public class EvidenceResource {
    record Request(String method, String path, int status) {
    }

    record Evidence(List<Request> requests, List<RefundLedger.Result> refunds) {
    }

    private final DataSource dataSource;

    EvidenceResource(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    // Record the HTTP outcome outside the refund transaction, including rejections.
    @ServerResponseFilter
    void recordResponse(ContainerRequestContext request, ContainerResponseContext response) throws SQLException {
        String path = request.getUriInfo().getRequestUri().getRawPath();
        if (!path.startsWith("/orders/") && !path.startsWith("/refunds/")) {
            return;
        }
        try (var db = dataSource.getConnection();
                var insert = db.prepareStatement("INSERT INTO http_requests (method, path, status) VALUES (?, ?, ?)")) {
            insert.setString(1, request.getMethod());
            insert.setString(2, path);
            insert.setInt(3, response.getStatus());
            insert.executeUpdate();
        }
    }

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    public Evidence read() throws SQLException {
        var requests = new ArrayList<Request>();
        var refunds = new ArrayList<RefundLedger.Result>();
        try (var db = dataSource.getConnection(); var sql = db.createStatement()) {
            try (var rows = sql.executeQuery("SELECT method, path, status FROM http_requests ORDER BY id")) {
                while (rows.next()) {
                    requests.add(new Request(rows.getString(1), rows.getString(2), rows.getInt(3)));
                }
            }
            try (var rows = sql.executeQuery("""
                    SELECT order_id, amount_cents, remaining_cents, request_id FROM refunds ORDER BY id
                    """)) {
                while (rows.next()) {
                    refunds.add(new RefundLedger.Result(rows.getString(1), rows.getInt(2), rows.getInt(3),
                            rows.getString(4), "ISSUED"));
                }
            }
        }
        return new Evidence(requests, refunds);
    }
}
