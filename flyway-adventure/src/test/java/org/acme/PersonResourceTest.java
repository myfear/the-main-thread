package org.acme;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.LocalDateTime;
import java.util.List;

import javax.sql.DataSource;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;

import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;
import tools.jackson.databind.ObjectMapper;

@QuarkusTest
class PersonResourceTest {
    @Inject
    DataSource dataSource;

    @Inject
    ObjectMapper json;

    @TestHTTPResource("/people")
    URI people;

    record Entry(long id, String name, String email, LocalDateTime registeredAt) {
    }

    @Test
    void freshInstallReturnsTheValuesStoredByPostgres() throws Exception {
        try (var connection = dataSource.getConnection(); var sql = connection.createStatement();
                var rows = sql.executeQuery("""
                        SELECT string_agg(version, ',' ORDER BY installed_rank), bool_and(success)
                        FROM flyway_schema_history
                        """)) {
            assertTrue(rows.next());
            assertEquals("1,2", rows.getString(1));
            assertTrue(rows.getBoolean(2));
        }
        try (var client = HttpClient.newHttpClient()) {
            var alice = create(client, "Alice", "alice@example.com");
            var bob = create(client, "Bob", "bob@example.com");
            assertTrue(alice.id() > 0);
            assertTrue(bob.id() > alice.id());

            var get = HttpRequest.newBuilder(people).GET().build();
            var response = client.send(get, HttpResponse.BodyHandlers.ofString());
            assertEquals(200, response.statusCode());
            assertEquals(List.of(alice, bob), List.of(json.readValue(response.body(), Entry[].class)));
        }
    }

    private Entry create(HttpClient client, String name, String email) throws Exception {
        var request = HttpRequest.newBuilder(people)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(
                        new PersonResource.NewPerson(name, email))))
                .build();
        var response = client.send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(201, response.statusCode(), response.body());
        var entry = json.readValue(response.body(), Entry.class);
        assertEquals(name, entry.name());
        assertEquals(email, entry.email());
        assertNotNull(entry.registeredAt());

        try (var connection = dataSource.getConnection();
                var statement = connection.prepareStatement(
                        "SELECT id, registered_at FROM person WHERE email = ?")) {
            statement.setString(1, email);
            try (var rows = statement.executeQuery()) {
                assertTrue(rows.next());
                assertEquals(entry.id(), rows.getLong("id"));
                assertEquals(entry.registeredAt(), rows.getObject("registered_at", LocalDateTime.class));
            }
        }
        return entry;
    }
}
