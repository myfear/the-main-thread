package com.themainthread.refund;

import java.sql.Connection;
import java.sql.SQLException;

import javax.sql.DataSource;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import io.quarkus.runtime.Startup;

@ApplicationScoped
class RefundLedger {
    record Order(String orderId, String status, int remainingCents) {
    }

    record Result(String orderId, int amountCents, int remainingCents, String requestId, String status) {
    }

    static class Rejected extends RuntimeException {
        final int status;

        Rejected(int status, String error) {
            super(error);
            this.status = status;
        }
    }

    private final DataSource dataSource;

    RefundLedger(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Startup
    void initialize() throws SQLException {
        try (var db = dataSource.getConnection(); var sql = db.createStatement()) {
            sql.execute("""
                    CREATE TABLE orders (
                        order_id VARCHAR PRIMARY KEY, status VARCHAR NOT NULL,
                        remaining_cents INT NOT NULL CHECK (remaining_cents >= 0))
                    """);
            sql.execute("""
                    INSERT INTO orders VALUES ('ORD-100', 'PAID', 5000),
                                              ('ORD-200', 'UNPAID', 0),
                                              ('ORD-300', 'PAID', 5000)
                    """);
            sql.execute("""
                    CREATE TABLE refunds (
                        id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
                        order_id VARCHAR REFERENCES orders, request_id VARCHAR NOT NULL,
                        amount_cents INT NOT NULL, remaining_cents INT NOT NULL,
                        UNIQUE(order_id, request_id))
                    """);
            sql.execute("""
                    CREATE TABLE http_requests (
                        id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
                        method VARCHAR NOT NULL, path VARCHAR NOT NULL, status INT NOT NULL)
                    """);
        }
    }

    Order getOrder(String orderId) throws SQLException {
        try (var db = dataSource.getConnection()) {
            return readOrder(db, orderId, false);
        }
    }

    private Order readOrder(Connection db, String orderId, boolean lock) throws SQLException {
        String query = "SELECT status, remaining_cents FROM orders WHERE order_id = ?";
        try (var sql = db.prepareStatement(lock ? query + " FOR UPDATE" : query)) {
            sql.setString(1, orderId);
            try (var row = sql.executeQuery()) {
                if (!row.next()) {
                    throw new Rejected(404, "ORDER_NOT_FOUND");
                }
                return new Order(orderId, row.getString(1), row.getInt(2));
            }
        }
    }

    Result calculate(String orderId, int amount) throws SQLException {
        return project(getOrder(orderId), amount);
    }

    private Result project(Order order, int amount) {
        if (!"PAID".equals(order.status())) {
            throw new Rejected(409, "ORDER_NOT_PAID");
        }
        if (amount <= 0) {
            throw new Rejected(400, "INVALID_AMOUNT");
        }
        if (amount > order.remainingCents()) {
            throw new Rejected(409, "EXCEEDS_BALANCE");
        }
        return new Result(order.orderId(), amount, order.remainingCents() - amount, null, "CALCULATED");
    }

    @Transactional(rollbackOn = SQLException.class)
    Result issue(String orderId, int amount, String requestId) throws SQLException {
        try (var db = dataSource.getConnection()) {
            // Serialize changes to this order. A retry must see the original receipt
            // even if its amount now exceeds the available balance.
            Order current = readOrder(db, orderId, true);
            try (var lookup = db.prepareStatement(
                    "SELECT amount_cents, remaining_cents FROM refunds WHERE order_id = ? AND request_id = ?")) {
                lookup.setString(1, orderId);
                lookup.setString(2, requestId);
                try (var row = lookup.executeQuery()) {
                    if (row.next()) {
                        if (row.getInt(1) != amount) {
                            throw new Rejected(409, "REQUEST_ID_CONFLICT");
                        }
                        return new Result(orderId, amount, row.getInt(2), requestId, "ISSUED");
                    }
                }
            }

            int remaining = project(current, amount).remainingCents();
            try (var update = db.prepareStatement("UPDATE orders SET remaining_cents = ? WHERE order_id = ?");
                    var insert = db.prepareStatement("""
                            INSERT INTO refunds (order_id, request_id, amount_cents, remaining_cents)
                            VALUES (?, ?, ?, ?)
                            """)) {
                update.setInt(1, remaining);
                update.setString(2, orderId);
                update.executeUpdate();
                insert.setString(1, orderId);
                insert.setString(2, requestId);
                insert.setInt(3, amount);
                insert.setInt(4, remaining);
                insert.executeUpdate();
            }
            return new Result(orderId, amount, remaining, requestId, "ISSUED");
        }
    }
}
