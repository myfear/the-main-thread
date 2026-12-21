package com.example;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusIntegrationTest;
import io.restassured.http.ContentType;

@QuarkusIntegrationTest
class BookstoreIT {

    @Test
    void authorAndBookUpdatesSurviveSeparateRequests() {
        long authorId = given().contentType(ContentType.JSON)
                .body("""
                        {"name":"Ursula Le Guin","country":"USA"}
                        """)
                .post("/authors").then().statusCode(201).extract().jsonPath().getLong("id");
        given().contentType(ContentType.JSON)
                .body("""
                        {"name":"Ursula K. Le Guin","country":"USA"}
                        """)
                .put("/authors/{id}", authorId).then().statusCode(200);
        given().get("/authors/country/USA").then().statusCode(200)
                .body("[0].name", equalTo("Ursula K. Le Guin"));

        long bookId = given().contentType(ContentType.JSON)
                .body("""
                        {"title":"The Left Hand of Darkness","year":1970,"author":{"id":%d}}
                        """.formatted(authorId))
                .post("/books").then().statusCode(201).extract().jsonPath().getLong("id");
        given().contentType(ContentType.JSON)
                .body("""
                        {"title":"The Left Hand of Darkness","year":1969}
                        """)
                .put("/books/{id}", bookId).then().statusCode(200);
        given().get("/books/since/1969").then().statusCode(200)
                .body("[0].year", equalTo(1969))
                .body("[0].author.name", equalTo("Ursula K. Le Guin"));
        given().get("/books/since/1970").then().statusCode(200).body("$", hasSize(0));
        given().delete("/books/older-than/1970").then().statusCode(200).body(equalTo("1"));
        given().contentType(ContentType.JSON).body("{}")
                .put("/books/{id}", bookId).then().statusCode(404);
        given().delete("/authors/{id}", authorId).then().statusCode(204);
    }
}
