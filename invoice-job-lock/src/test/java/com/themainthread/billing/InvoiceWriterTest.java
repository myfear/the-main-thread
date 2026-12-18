package com.themainthread.billing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.sql.SQLException;
import java.time.YearMonth;

import javax.sql.DataSource;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.TestTransaction;
import io.quarkus.test.junit.QuarkusTest;

@QuarkusTest
class InvoiceWriterTest {
    private static final YearMonth NOVEMBER = YearMonth.of(2026, 11);

    @Inject
    InvoiceWriter writer;

    @Inject
    DataSource dataSource;

    @Test
    @TestTransaction
    void onlyTheSameCustomerAndBillingMonthConflict() throws SQLException {
        assertEquals("INSERTED", writer.issue(71, NOVEMBER, "A", Mode.UNIQUE).outcome());
        assertEquals("DUPLICATE", writer.issue(71, NOVEMBER, "B", Mode.UNIQUE).outcome());
        assertEquals("INSERTED", writer.issue(72, NOVEMBER, "B", Mode.UNIQUE).outcome());
        assertEquals("INSERTED", writer.issue(71, NOVEMBER.plusMonths(1), "B", Mode.UNIQUE).outcome());
        assertEquals("INSERTED", writer.issue(71, NOVEMBER.plusYears(1), "B", Mode.UNIQUE).outcome());
    }

    @Test
    @TestTransaction
    void aSkippedRunCanRetryAfterTheLockHolderRollsBack() throws SQLException {
        class BillingFailure extends RuntimeException {
        }

        assertThrows(BillingFailure.class, () -> QuarkusTransaction.requiringNew().call(() -> {
            assertEquals("INSERTED", writer.issue(73, NOVEMBER, "A", Mode.BOTH).outcome());
            var blocked = QuarkusTransaction.requiringNew().call(() -> writer.issue(73, NOVEMBER, "B", Mode.BOTH));
            assertEquals("BUSY", blocked.lockResult());
            assertEquals("SKIPPED", blocked.outcome());
            throw new BillingFailure();
        }));

        var retry = writer.issue(73, NOVEMBER, "B", Mode.BOTH);
        assertEquals("ACQUIRED", retry.lockResult());
        assertEquals("INSERTED", retry.outcome());
    }

    @Test
    @TestTransaction
    void postgresRejectsAPlainDuplicateInsertWithoutAnAdvisoryLock() throws SQLException {
        assertEquals("INSERTED", writer.issue(74, NOVEMBER, "A", Mode.UNIQUE).outcome());
        try (var connection = dataSource.getConnection(); var statement = connection.createStatement()) {
            var duplicate = assertThrows(SQLException.class, () -> statement.executeUpdate("""
                    INSERT INTO invoice (customer_id, billing_month, replica)
                    VALUES (74, DATE '2026-11-01', 'B')
                    """));
            assertEquals("23505", duplicate.getSQLState());
        }
    }
}
