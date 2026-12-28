package dev.adventure;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.is;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;

@QuarkusTest
class ForgeResourceTest {

    @Test
    void craftsSword() {
        given()
                .when().post("/forge")
                .then().statusCode(200)
                .body(is("Legendary Sword forged!"));
    }
}
