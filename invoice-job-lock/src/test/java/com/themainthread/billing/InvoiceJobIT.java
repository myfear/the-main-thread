package com.themainthread.billing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.jboss.logging.Logger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.quarkus.test.common.DevServicesContext;
import io.quarkus.test.junit.QuarkusIntegrationTest;

@QuarkusIntegrationTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class InvoiceJobIT {
    private static final Logger LOG = Logger.getLogger(InvoiceJobIT.class);
    private static final Path REPORT = Path.of("target/invoice-runs.txt");
    private static final String JDBC = "quarkus.datasource.jdbc.url";
    private static final String USER = "quarkus.datasource.username";
    private static final String PASSWORD = "quarkus.datasource.password";

    DevServicesContext services;
    private Process replicaB;
    private Map<String, String> db;
    private final StringBuilder trace = new StringBuilder();

    @BeforeEach
    void startSecondReplica() throws Exception {
        if (replicaB != null) {
            return;
        }
        db = services.devServicesProperties();
        assertTrue(db.containsKey(JDBC), "Run with PostgreSQL Dev Services, without a datasource URL override");
        var builder = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-Dbilling.replica=B", "-jar", "target/quarkus-app/quarkus-run.jar");
        builder.environment().put("QUARKUS_DATASOURCE_JDBC_URL", db.get(JDBC));
        builder.environment().put("QUARKUS_DATASOURCE_USERNAME", db.get(USER));
        builder.environment().put("QUARKUS_DATASOURCE_PASSWORD", db.get(PASSWORD));
        replicaB = builder.redirectErrorStream(true).redirectOutput(Path.of("target/replica-b.log").toFile()).start();
        try (var connection = connect(); var sql = connection.createStatement();
                var version = sql.executeQuery("SHOW server_version")) {
            version.next();
            Files.writeString(REPORT, "PostgreSQL " + version.getString(1) + "\n");
        }
    }

    @AfterAll
    void stopSecondReplica() throws InterruptedException {
        if (replicaB != null) {
            replicaB.destroy();
            if (!replicaB.waitFor(5, TimeUnit.SECONDS)) {
                replicaB.destroyForcibly().waitFor();
            }
        }
    }

    private Connection connect() throws SQLException {
        return DriverManager.getConnection(db.get(JDBC), db.get(USER), db.get(PASSWORD));
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({
            "NONE,   overlap, OFF,      INSERTED,  2",
            "NONE,   late,    OFF,      INSERTED,  2",
            "LOCK,   overlap, BUSY,     SKIPPED,   1",
            "LOCK,   late,    ACQUIRED, INSERTED,  2",
            "BOTH,   overlap, BUSY,     SKIPPED,   1",
            "BOTH,   late,    ACQUIRED, DUPLICATE, 1",
            "UNIQUE, overlap, OFF,      DUPLICATE, 1",
            "UNIQUE, late,    OFF,      DUPLICATE, 1"
    })
    void runMonthEnd(Mode mode, String timing, String expectedLock, String expectedOutcome, int expectedRows)
            throws Exception {
        trace.setLength(0);
        event(mode + " " + timing);
        try (var observer = connect(); var sql = observer.createStatement()) {
            sql.executeUpdate("TRUNCATE invoice, invoice_unchecked, job_tick RESTART IDENTITY");
            sql.executeUpdate("UPDATE job_result SET outcome = NULL");
            Receipt a;
            if (timing.equals("overlap")) {
                overlap(observer, mode);
                a = awaitResult(observer, "A");
            } else {
                tick(observer, "A", mode);
                a = awaitResult(observer, "A");
                assertEquals(List.of("1 42 2026-11-01 A"), invoices(observer, mode));
                boolean locked = holdsInvoiceLock(observer, a.backend());
                assertFalse(locked);
                event("A committed, visible invoices = 1, advisory lock = " + locked);
                tick(observer, "B", mode);
            }
            var b = awaitResult(observer, "B");
            assertNotEquals(a.jvm(), b.jvm());
            assertEquals(replicaB.pid(), b.jvm());
            assertNotEquals(a.backend(), b.backend());
            assertEquals(mode.usesLock() ? "ACQUIRED" : "OFF", a.lock());
            assertEquals("INSERTED", a.outcome());
            assertEquals(expectedLock, b.lock());
            assertEquals(expectedOutcome, b.outcome());
            event("A " + a);
            event("B " + b);
            var rows = invoices(observer, mode);
            event("committed invoices = " + rows.size());
            rows.forEach(row -> event("  " + row));
            assertEquals(expectedRows, rows.size());
            assertEquals("1 42 2026-11-01 A", rows.getFirst());
            if (expectedRows == 2) {
                assertEquals("2 42 2026-11-01 B", rows.getLast());
            }
            Files.writeString(REPORT, "\n" + trace, StandardOpenOption.APPEND);
            LOG.info("\n" + trace);
        }
    }

    private void overlap(Connection observer, Mode mode) throws Exception {
        // Only A's final UPDATE needs this row. Its invoice INSERT has already executed when it blocks.
        try (var gate = connect(); var sql = gate.createStatement()) {
            gate.setAutoCommit(false);
            int gatePid;
            try (var rows = sql.executeQuery("SELECT pg_backend_pid() FROM job_result WHERE replica = 'A' FOR UPDATE")) {
                assertTrue(rows.next());
                gatePid = rows.getInt(1);
            }
            tick(observer, "A", mode);
            int aPid = awaitBlocked(observer, gatePid, "UPDATE job_result");
            assertTrue(invoices(observer, mode).isEmpty());
            boolean locked = holdsInvoiceLock(observer, aPid);
            assertEquals(mode.usesLock(), locked);
            event("A waiting at result update, visible invoices = 0, advisory lock = " + locked);
            tick(observer, "B", mode);
            if (mode == Mode.UNIQUE) {
                int bPid = awaitBlocked(observer, aPid, "INSERT INTO invoice");
                event("B backend " + bPid + " waiting for A backend " + aPid + " at insert");
            } else {
                var b = awaitResult(observer, "B");
                event("B committed " + b.lock() + " " + b.outcome() + " before A");
            }
            gate.commit();
            event("released A");
        }
    }

    private void tick(Connection observer, String replica, Mode mode) throws SQLException {
        try (var insert = observer.prepareStatement("""
                INSERT INTO job_tick (replica, customer_id, billing_month, mode)
                VALUES (?, 42, DATE '2026-11-01', ?)
                """)) {
            insert.setString(1, replica);
            insert.setString(2, mode.name());
            insert.executeUpdate();
            event("tick " + replica);
        }
    }

    private boolean holdsInvoiceLock(Connection observer, int backend) throws SQLException {
        try (var query = observer.prepareStatement("""
                SELECT 1 FROM pg_locks WHERE locktype = 'advisory' AND granted
                AND pid = ? AND classid = 42 AND objid = 202611 AND objsubid = 2
                """)) {
            query.setInt(1, backend);
            try (var rows = query.executeQuery()) {
                return rows.next();
            }
        }
    }

    private int awaitBlocked(Connection observer, int blocker, String prefix) throws Exception {
        try (var query = observer.prepareStatement("""
                SELECT pid FROM pg_stat_activity WHERE datname = current_database()
                AND ? = ANY(pg_blocking_pids(pid)) AND query LIKE ?
                """)) {
            query.setInt(1, blocker);
            query.setString(2, prefix + "%");
            return await(query, prefix + " waiting on backend " + blocker, rows -> rows.getInt(1));
        }
    }

    private Receipt awaitResult(Connection observer, String replica) throws Exception {
        try (var query = observer.prepareStatement("""
                SELECT jvm_pid, backend_pid, lock_result, outcome FROM job_result
                WHERE replica = ? AND outcome IS NOT NULL
                """)) {
            query.setString(1, replica);
            return await(query, "commit from " + replica,
                    rows -> new Receipt(rows.getLong(1), rows.getInt(2), rows.getString(3), rows.getString(4)));
        }
    }

    private <T> T await(PreparedStatement query, String condition, ReadRow<T> read) throws Exception {
        long start = System.nanoTime();
        while (System.nanoTime() - start < Duration.ofSeconds(20).toNanos()) {
            assertTrue(replicaB.isAlive(), "B exited. See target/replica-b.log");
            try (var rows = query.executeQuery()) {
                if (rows.next()) {
                    return read.from(rows);
                }
            }
            Thread.sleep(25);
        }
        return fail("Timed out waiting for " + condition + "\n" + trace);
    }

    private List<String> invoices(Connection observer, Mode mode) throws SQLException {
        String table = mode.usesUniqueKey() ? "invoice" : "invoice_unchecked";
        try (var sql = observer.createStatement();
                var rows = sql.executeQuery("SELECT id, customer_id, billing_month, replica FROM " + table + " ORDER BY id")) {
            var invoices = new ArrayList<String>();
            while (rows.next()) {
                invoices.add("%d %d %s %s".formatted(rows.getLong(1), rows.getInt(2), rows.getString(3), rows.getString(4)));
            }
            return invoices;
        }
    }

    private void event(String message) {
        trace.append(message).append('\n');
    }

    private interface ReadRow<T> {
        T from(ResultSet rows) throws SQLException;
    }

    private record Receipt(long jvm, int backend, String lock, String outcome) {
        @Override
        public String toString() {
            return lock + " " + outcome + " jvm=" + jvm + " backend=" + backend;
        }
    }
}
