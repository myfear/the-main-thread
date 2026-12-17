package com.example;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;

@QuarkusTest
class PostResourceTest {

    private static final Map<String, Object> PUBLIC_TEXT = Map.of(
            "id", 1, "type", "text", "title", "My Thoughts", "author", "Alice",
            "body", "Quarkus is fast.", "wordCount", 3);
    private static final Map<String, Object> PUBLIC_VIDEO = Map.of(
            "id", 2, "type", "video", "title", "Funny Cat", "author", "Bob",
            "videoUrl", "https://example.org/cat.mp4", "durationSeconds", 60);

    @Test
    void missingOrUnknownRoleGetsOnlyPublicFields() {
        assertView("", PUBLIC_TEXT, PUBLIC_VIDEO);
        assertView("?role=unknown", PUBLIC_TEXT, PUBLIC_VIDEO);
    }

    @Test
    void subscribersSeePremiumFieldsAndOnlyAdminsSeeTheRating() {
        var text = new HashMap<>(PUBLIC_TEXT);
        text.put("views", 1000);
        text.put("adRevenue", 50.0f);

        var video = new HashMap<>(PUBLIC_VIDEO);
        video.put("views", 50000);
        video.put("adRevenue", 2500.0f);
        video.put("bitrate", "4k");
        video.put("fileSize", "3000 MB");

        assertView("?role=subscriber", text, video);
        assertView("?role=SuBsCrIbEr", text, video);

        video.put("fsk", "12");
        assertView("?role=admin", text, video);
        assertView("?role=ADMIN", text, video);
    }

    private void assertView(String query, Map<String, Object> text, Map<String, Object> video) {
        List<Map<String, Object>> posts = given()
                .when().get("/api/content" + query)
                .then().statusCode(200).contentType(ContentType.JSON)
                .extract().jsonPath().getList("");

        // Comparing entire maps catches extra fields, including fields serialized as null.
        assertEquals(List.of(text, video), posts, "List " + query);
        for (var post : posts) {
            String path = "/api/content/" + post.get("id") + query;
            var item = given()
                    .when().get(path)
                    .then().statusCode(200).contentType(ContentType.JSON)
                    .extract().jsonPath().getMap("");
            assertEquals(post, item, path);
        }
    }

    @Test
    void missingContentReturnsJsonError() {
        var error = given()
                .when().get("/api/content/999")
                .then().statusCode(404).contentType(ContentType.JSON)
                .extract().jsonPath().getMap("");
        assertEquals(Map.of("error", "Content not found"), error);
    }
}
