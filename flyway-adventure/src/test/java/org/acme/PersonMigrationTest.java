package org.acme;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.UUID;

import javax.sql.DataSource;

import jakarta.inject.Inject;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;

@QuarkusTest
class PersonMigrationTest {
    @Inject
    DataSource dataSource;

    @Test
    void upgradeKeepsExistingRowsAndDoesNotRunTwice() throws SQLException {
        String schema = "upgrade_" + UUID.randomUUID().toString().replace("-", "");
        try (var connection = dataSource.getConnection(); var sql = connection.createStatement()) {
            sql.execute("CREATE SCHEMA " + schema);
            var v1 = Flyway.configure().dataSource(dataSource).defaultSchema(schema).target("1").load();
            assertEquals(1, v1.migrate().migrationsExecuted);
            sql.executeUpdate("""
                    INSERT INTO %1$s.person (id, name, email)
                    VALUES (nextval('%1$s.person_seq'), 'Grace', 'grace@example.com'),
                           (nextval('%1$s.person_seq'), 'Ada', 'ada@example.com')
                    """.formatted(schema));

            var latest = Flyway.configure().dataSource(dataSource).defaultSchema(schema).load();
            assertEquals(1, latest.migrate().migrationsExecuted);
            assertEquals(0, latest.migrate().migrationsExecuted);

            try (var rows = sql.executeQuery("SELECT id, name, registered_at FROM " + schema
                    + ".person ORDER BY id")) {
                assertTrue(rows.next());
                assertEquals(1, rows.getLong("id"));
                assertEquals("Grace", rows.getString("name"));
                var timestamp = rows.getObject("registered_at", LocalDateTime.class);
                assertNotNull(timestamp);
                assertTrue(rows.next());
                assertEquals(51, rows.getLong("id"));
                assertEquals("Ada", rows.getString("name"));
                assertEquals(timestamp, rows.getObject("registered_at", LocalDateTime.class));
                assertFalse(rows.next());
            }
        }
    }
}
