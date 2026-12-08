package com.themainthread.tabc;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.blankOrNullString;
import static org.hamcrest.Matchers.oneOf;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;

@QuarkusTest
class LabResourceTest {
    @Test
    void runtimeIdentityPersistsAcrossRequests() {
        JsonPath first = given().when().get("/info").then().statusCode(200).contentType(ContentType.JSON)
                .body("javaVersion", not(blankOrNullString()), "runtimeName", not(blankOrNullString()),
                        "osName", not(blankOrNullString()), "osArch", not(blankOrNullString()),
                        "availableProcessors", greaterThan(0), "packaging", is(oneOf("jvm", "native")))
                .extract().jsonPath();
        UUID id = UUID.fromString(first.getString("instanceId"));
        Instant start = Instant.parse(first.getString("startedAt"));
        JsonPath second = given().get("/info").then().statusCode(200).extract().jsonPath();
        assertEquals(id, UUID.fromString(second.getString("instanceId")));
        assertEquals(start, Instant.parse(second.getString("startedAt")));
    }

    @Test
    void counterStartsAtZeroAndIncrements() {
        given().get("/counter").then().statusCode(200).contentType(ContentType.JSON).body("value", equalTo(0));
        given().post("/counter").then().statusCode(200).contentType(ContentType.JSON).body("value", equalTo(1));
        given().post("/counter").then().statusCode(200).body("value", equalTo(2));
        given().get("/counter").then().statusCode(200).body("value", equalTo(2));
    }

    @Test
    void computeHasAFixedInputAndChecksum() {
        for (int request = 0; request < 2; request++) {
            given().get("/compute").then().statusCode(200).contentType(ContentType.JSON)
                    .body("iterations", equalTo(1_000_000), "checksum", equalTo("d29f3f05"));
        }
    }
}
