package com.themainthread.billing;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.YearMonth;

import javax.sql.DataSource;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import io.quarkus.scheduler.Scheduled;

@ApplicationScoped
class MonthEndJob {
    private final DataSource dataSource;
    private final InvoiceWriter writer;
    private final String replica;

    MonthEndJob(DataSource dataSource, InvoiceWriter writer, BillingConfig config) {
        this.dataSource = dataSource;
        this.writer = writer;
        this.replica = config.replica();
    }

    @Scheduled(every = "1s", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    @Transactional(rollbackOn = SQLException.class)
    void run() throws SQLException {
        try (var connection = dataSource.getConnection()) {
            Tick tick = takeTick(connection);
            if (tick != null) {
                Attempt result = writer.issue(tick.customer(), tick.month(), replica, tick.mode());
                recordResult(connection, result);
            }
        }
    }

    // One tick per replica lets the experiment replay the same month without changing the clock.
    private Tick takeTick(Connection connection) throws SQLException {
        try (var statement = connection.prepareStatement("""
                DELETE FROM job_tick WHERE replica = ?
                RETURNING customer_id, billing_month, mode
                """)) {
            statement.setString(1, replica);
            try (var rows = statement.executeQuery()) {
                if (!rows.next()) {
                    return null;
                }
                return new Tick(rows.getInt(1), YearMonth.from(rows.getObject(2, LocalDate.class)),
                        Mode.valueOf(rows.getString(3)));
            }
        }
    }

    private void recordResult(Connection connection, Attempt result) throws SQLException {
        try (var update = connection.prepareStatement("""
                UPDATE job_result
                SET jvm_pid = ?, backend_pid = pg_backend_pid(), lock_result = ?, outcome = ?
                WHERE replica = ?
                """)) {
            update.setLong(1, ProcessHandle.current().pid());
            update.setString(2, result.lockResult());
            update.setString(3, result.outcome());
            update.setString(4, replica);
            if (update.executeUpdate() != 1) {
                throw new SQLException("No job_result row for replica " + replica);
            }
        }
    }

    private record Tick(int customer, YearMonth month, Mode mode) {
    }
}
