package com.themainthread.callback;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.matchesPattern;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.Set;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;

@QuarkusTest
public class PracticeResourceTest {
    @Test
    void snapshotContainsOnlyPublicPracticeData() {
        long before = Instant.now().getEpochSecond();
        var body = given().when().get("/api/practice").then()
                .statusCode(200).contentType(ContentType.JSON)
                .header("Cache-Control", containsString("no-store"))
                .body("periodSeconds", equalTo(30))
                .body("code", matchesPattern("[0-9]{6}"))
                .extract().jsonPath();

        assertEquals(Set.of("epochSecond", "periodSeconds", "code"), body.getMap("$").keySet());
        long timestamp = body.getLong("epochSecond");
        assertTrue(timestamp >= before && timestamp <= Instant.now().getEpochSecond());
        assertEquals(PracticeCode.at(Instant.ofEpochSecond(timestamp)), body.getString("code"));
    }

    @Test
    void hasNoCodeSubmissionOrPairingEndpoint() {
        given().when().post("/api/practice").then().statusCode(405);
        given().when().get("/api/pair").then().statusCode(404);
    }

    @Test
    void servesTheExerciseAndItsLocalAssets() {
        given().when().get("/").then().statusCode(200).body(containsString("Family callback"));
        given().when().get("/practice.js").then().statusCode(200).body(containsString("/api/practice"));
        given().when().get("/practice.css").then().statusCode(200);
        given().when().get("/wordmark.png").then().statusCode(200).contentType("image/png");
    }
}
