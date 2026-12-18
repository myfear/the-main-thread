package com.themainthread.billing;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.YearMonth;

import javax.sql.DataSource;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

@ApplicationScoped
class InvoiceWriter {
    private static final String INSERT_UNCHECKED = """
            INSERT INTO invoice_unchecked (customer_id, billing_month, replica)
            VALUES (?, ?, ?)
            """;
    private static final String INSERT_UNIQUE = """
            INSERT INTO invoice (customer_id, billing_month, replica)
            VALUES (?, ?, ?)
            ON CONFLICT (customer_id, billing_month) DO NOTHING
            """;

    private final DataSource dataSource;

    InvoiceWriter(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Transactional(rollbackOn = SQLException.class)
    Attempt issue(int customer, YearMonth month, String replica, Mode mode) throws SQLException {
        try (var connection = dataSource.getConnection()) {
            String lock = "OFF";
            if (mode.usesLock()) {
                if (!tryLock(connection, customer, month)) {
                    return new Attempt("BUSY", "SKIPPED");
                }
                lock = "ACQUIRED";
            }

            String sql = mode.usesUniqueKey() ? INSERT_UNIQUE : INSERT_UNCHECKED;
            try (var insert = connection.prepareStatement(sql)) {
                insert.setInt(1, customer);
                insert.setObject(2, month.atDay(1));
                insert.setString(3, replica);
                int rows = insert.executeUpdate();
                return new Attempt(lock, rows == 1 ? "INSERTED" : "DUPLICATE");
            }
        }
    }

    private boolean tryLock(Connection connection, int customer, YearMonth month) throws SQLException {
        try (var lock = connection.prepareStatement("SELECT pg_try_advisory_xact_lock(?, ?)")) {
            lock.setInt(1, customer);
            lock.setInt(2, month.getYear() * 100 + month.getMonthValue());
            try (var result = lock.executeQuery()) {
                result.next();
                return result.getBoolean(1);
            }
        }
    }
}
