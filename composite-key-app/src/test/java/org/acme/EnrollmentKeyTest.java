package org.acme;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.sql.SQLException;
import java.util.Set;
import java.util.TreeMap;

import javax.sql.DataSource;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;

@QuarkusTest
class EnrollmentKeyTest {

    @Inject
    DataSource dataSource;

    @Test
    void bothComponentsIdentifyAnEnrollment() {
        var id = new EnrollmentId("S001", "CS101");
        var copy = new EnrollmentId("S001", "CS101");
        assertEquals(id, copy);
        assertEquals(id.hashCode(), copy.hashCode());
        assertNotEquals(id, new EnrollmentId("S001", "MA201"));
        assertNotEquals(id, new EnrollmentId("S002", "CS101"));
    }

    @Test
    void h2UsesBothColumnsAsItsPrimaryKey() throws SQLException {
        try (var connection = dataSource.getConnection();
                var keys = connection.getMetaData().getPrimaryKeys(null, "PUBLIC", "ENROLLMENT")) {
            var columns = new TreeMap<Integer, String>();
            while (keys.next()) {
                columns.put(keys.getInt("KEY_SEQ"), keys.getString("COLUMN_NAME"));
            }
            assertEquals(2, columns.size());
            assertEquals(Set.of("COURSE_CODE", "STUDENT_ID"), Set.copyOf(columns.values()));
        }
    }

    @Test
    void h2RejectsADuplicateEvenWithoutPanache() throws SQLException {
        try (var connection = dataSource.getConnection();
                var statement = connection.createStatement()) {
            var duplicate = assertThrows(SQLException.class, () -> statement.executeUpdate(
                    "INSERT INTO enrollment (student_id, course_code, grade) VALUES ('S001', 'CS101', 70)"));
            assertEquals("23505", duplicate.getSQLState());
        }
    }
}
