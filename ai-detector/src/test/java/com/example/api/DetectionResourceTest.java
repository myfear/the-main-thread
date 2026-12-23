package com.example.api;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.not;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.example.service.EmbeddingService;

import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ValidatableResponse;

@QuarkusTest
@QuarkusTestResource(OllamaStub.class)
class DetectionResourceTest {
    private ValidatableResponse detect(String text) {
        return given().contentType("application/json").body("{\"text\":\"" + text + "\"}")
                .post("/api/detect").then().statusCode(200);
    }

    @Test
    void sentenceBoundaryChangesOnlyTheApplicableRuleWithTiedVectors() {
        detect("I read the logs. Then I restarted Quarkus.")
                .body("stats.sentences", equalTo(2), "stats.words", equalTo(8))
                .body("stats.meanLength", equalTo(4f), "stats.burstiness", equalTo(0f))
                .body("stats.lexicalDiversity", equalTo(0.875f))
                .body("referenceGap", equalTo(0f), "matches", contains("Similar sentence lengths"));
        detect("I read the logs, then I restarted Quarkus.")
                .body("stats.sentences", equalTo(1), "stats.words", equalTo(8))
                .body("stats.meanLength", equalTo(8f), "matches", empty());
    }

    @Test
    void termMatchingIgnoresCaseAndPunctuation() {
        detect("Overall, this is CRUCIAL!").body("stats.termHits", equalTo(2), "matches", contains("Word on the list"));
    }

    @Test
    void subtractsOceanSimilarityFromTechnologySimilarity() {
        detect(EmbeddingService.OCEAN).body("referenceGap", equalTo(-1f), "matches", empty());
        detect(EmbeddingService.TECHNOLOGY).body("referenceGap", equalTo(1f),
                "matches", contains("Closer to the technology sentence"));
    }

    @Test
    void rejectsMissingOrWordlessInput() {
        for (String json : List.of("{}", "{\"text\":null}", "{\"text\":\"  \"}", "{\"text\":\"123...!\"}")) {
            given().contentType("application/json").body(json).post("/api/detect").then().statusCode(400)
                    .body("error", containsString("at least one word"));
        }
    }

    @Test
    void explainsMissingModelInBothInterfaces() {
        given().contentType("application/json").body("{\"text\":\"Unavailable\"}")
                .post("/api/detect").then().statusCode(503).body("error", containsString("mxbai-embed-large:335m"));
        given().formParam("text", "Unavailable").post("/").then().statusCode(200)
                .body(containsString("Check that Ollama"), containsString("Unavailable"));
    }

    @Test
    void rendersTheResultAndEscapesUserInput() {
        given().get("/").then().statusCode(200).body(containsString("Analyze text"));
        given().formParam("text", "<script>Overall</script>").post("/").then().statusCode(200)
                .body(containsString("Word on the list"), not(containsString("<script>Overall</script>")))
                .body(containsString("&lt;script&gt;"));
        given().formParam("text", " ").post("/").then().statusCode(200)
                .body(containsString("at least one word"));
    }
}
