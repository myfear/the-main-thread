package com.themainthread;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.sql.SQLException;
import java.util.UUID;

import javax.sql.DataSource;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.specification.RequestSpecification;

@QuarkusTest
class VendorTest {
    @Inject
    FieldCipher cipher;

    @Inject
    DataSource database;

    private RequestSpecification procurement() {
        return given().auth().preemptive().basic("procurement", "local-demo");
    }

    @Test
    void separatesRegistrationFromFinance() {
        String id = procurement().contentType("application/json").body("""
                {"company":"Example","country":"DE","iban":"DE89370400440532013000","taxId":"TEST-12345"}
                """).post("/vendors").then().statusCode(201).body("maskedIban", equalTo("•••• 3000"))
                .body(not(containsString("TEST-12345"))).extract().path("id");
        procurement().get("/vendors").then().statusCode(200).body(not(containsString("DE893704")))
                .body(not(containsString("TEST-12345")));
        String url = "/vendors/" + id + "/banking";
        given().get(url).then().statusCode(401);
        procurement().get(url).then().statusCode(403);
        given().auth().preemptive().basic("finance", "test-only").get(url).then().statusCode(200)
                .header("Cache-Control", "no-store").body("iban", equalTo("DE89370400440532013000"))
                .body("taxId", equalTo("TEST-12345"));
    }

    @Test
    void checksRawPostgresColumns() throws SQLException {
        String body = """
                {"company":"Repeat","country":"DE","iban":"DE89370400440532013000","taxId":"TEST-12345"}
                """;
        for (int i = 0; i < 2; i++) {
            procurement().contentType("application/json").body(body).post("/vendors").then().statusCode(201);
        }
        try (var connection = database.getConnection();
                var statement = connection.createStatement();
                var rows = statement.executeQuery("""
                        select count(*), count(distinct iban_ciphertext), count(distinct tax_id_ciphertext)
                        from vendor where company = 'Repeat' and iban_suffix = '3000'
                        and iban_ciphertext like 'v1:%' and tax_id_ciphertext like 'v1:%'
                        and iban_ciphertext not like '%DE893704%' and tax_id_ciphertext not like '%TEST-12345%'
                        """)) {
            rows.next();
            assertEquals(2, rows.getInt(1));
            assertEquals(2, rows.getInt(2));
            assertEquals(2, rows.getInt(3));
        }
    }

    @Test
    void rejectsIncompleteFields() {
        procurement().contentType("application/json").body("{}").post("/vendors").then().statusCode(400);
    }

    @Test
    void authenticatesFieldAndOwner() {
        UUID id = UUID.randomUUID();
        String encrypted = cipher.encrypt(id, "iban", "sample");
        assertNotEquals(encrypted, cipher.encrypt(id, "iban", "sample"));
        assertThrows(IllegalStateException.class, () -> cipher.decrypt(id, "taxId", encrypted));
        assertThrows(IllegalStateException.class, () -> cipher.decrypt(UUID.randomUUID(), "iban", encrypted));
        assertThrows(IllegalStateException.class, () -> cipher.decrypt(id, "iban", "v1:AAAA"));
    }
}
