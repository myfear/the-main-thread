package org.acme;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;

import javax.sql.DataSource;

import jakarta.inject.Inject;

import org.h2.tools.RunScript;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;
import tools.jackson.databind.json.JsonMapper;

@QuarkusTest
class EnrollmentResourceTest {

    private record Row(EnrollmentId id, int grade) {
    }

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final List<Row> INITIAL = List.of(
            new Row(new EnrollmentId("S001", "CS101"), 85),
            new Row(new EnrollmentId("S001", "MA201"), 92),
            new Row(new EnrollmentId("S002", "CS101"), 78));

    @TestHTTPResource("/enrollments")
    URI base;

    @Inject
    DataSource dataSource;

    private final HttpClient client = HttpClient.newHttpClient();

    @BeforeEach
    void checkStartingRows() throws Exception {
        assertEquals(INITIAL, list());
    }

    @AfterEach
    void restoreRows() throws Exception {
        client.close();
        try (var connection = dataSource.getConnection();
                var statement = connection.createStatement();
                var script = new InputStreamReader(getClass().getResourceAsStream("/data.sql"),
                        StandardCharsets.UTF_8)) {
            statement.executeUpdate("DELETE FROM enrollment");
            RunScript.execute(connection, script);
        }
    }

    @Test
    void createAndReadBack() throws Exception {
        var expected = new Row(new EnrollmentId("S003", "PH301"), 95);
        String created = request("POST", "", body("S003", "PH301", 95), 201);
        assertEquals(expected, JSON.readValue(created, Row.class));
        assertEquals(expected, get("/S003/PH301"));
        assertEquals(4, list().size());
    }

    @Test
    void duplicateDoesNotReplaceTheGrade() throws Exception {
        String conflict = request("POST", "", body("S001", "CS101", 70), 409);
        assertEquals("Enrollment already exists.", JSON.readTree(conflict).get("error").asString());
        assertEquals(INITIAL, list());
    }

    @Test
    void rejectEitherMismatchWithoutChangingAnyRow() throws Exception {
        request("PUT", "/S001/CS101", body("S001", "MA201", 60), 400);
        assertEquals(INITIAL, list());
        request("PUT", "/S001/CS101", body("S002", "CS101", 60), 400);
        assertEquals(INITIAL, list());
    }

    @Test
    void requireACompleteRequest() throws Exception {
        request("POST", "", body(" ", "CS101", 70), 400);
        request("PUT", "/S001/CS101", "{\"studentId\":\"S001\",\"courseCode\":\"CS101\"}", 400);
        assertEquals(INITIAL, list());
    }

    @Test
    void updateAndDeleteUseTheWholeKey() throws Exception {
        assertEquals(INITIAL.getFirst(), get("/S001/CS101"));
        var updated = new Row(new EnrollmentId("S001", "CS101"), 90);
        String result = request("PUT", "/S001/CS101", body("S001", "CS101", 90), 200);
        assertEquals(updated, JSON.readValue(result, Row.class));
        assertEquals(List.of(updated, INITIAL.get(1), INITIAL.get(2)), list());

        assertEquals("", request("DELETE", "/S002/CS101", null, 204));
        request("GET", "/S002/CS101", null, 404);
        request("DELETE", "/S002/CS101", null, 404);
        request("PUT", "/S002/CS101", body("S002", "CS101", 60), 404);
        assertEquals(updated, get("/S001/CS101"));
        assertEquals(List.of(updated, INITIAL.get(1)), list());
    }

    private List<Row> list() throws Exception {
        return List.of(JSON.readValue(request("GET", "", null, 200), Row[].class));
    }

    private Row get(String path) throws Exception {
        return JSON.readValue(request("GET", path, null, 200), Row.class);
    }

    private String body(String studentId, String courseCode, int grade) {
        return JSON.writeValueAsString(new EnrollmentResource.EnrollmentDTO(studentId, courseCode, grade));
    }

    private String request(String method, String path, String json, int status) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create(base + path));
        if (json != null) {
            builder.header("Content-Type", "application/json");
        }
        var body = json == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(json);
        var response = client.send(builder.method(method, body).build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(status, response.statusCode(), method + " " + path + " " + response.body());
        return response.body();
    }
}
