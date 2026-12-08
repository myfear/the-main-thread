package com.themainthread.jeveration;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;

import org.junit.jupiter.api.Test;

import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.path.json.JsonPath;

@QuarkusTest
@QuarkusTestResource(value = FixtureWorker.class, restrictToAnnotatedClass = true)
public class JobResourceTest {
    @TestHTTPResource
    URI service;
    CountDownLatch releaseRender;

    @Test
    void rejectsIncompleteRequestsAndUnknownAssets() {
        JobChecks.post(service, "render", "{\"prompt\":\"cottage\"}").then().statusCode(400);
        JobChecks.post(service, "render", "{\"prompt\":\"  \",\"seed\":0}").then().statusCode(400);
        JobChecks.post(service, "render", "{\"prompt\":\"cottage\",\"seed\":-1}").then().statusCode(400);
        JobChecks.post(service, "render", "{\"prompt\":\"cottage\",\"seed\":1.5}").then().statusCode(400);
        JobChecks.post(service, "render", "{\"prompt\":\"cottage\",\"seed\":\"7\"}").then().statusCode(400);
        JobChecks.post(service, "render", "{\"prompt\":123,\"seed\":0}").then().statusCode(400);
        JobChecks.post(service, "segment", "{\"assetId\":\"unknown\"}").then().statusCode(400);
        given().get(service.resolve("/jobs/00000000-0000-0000-0000-000000000001")).then().statusCode(404);
    }

    @Test
    void rejectsOverflowThenProcessesTheWaitingJobAfterAnInvalidRender() throws Exception {
        String room = "{\"assetId\":\"room-1\"}";
        URI render = JobChecks.submit(service, "render", "{\"prompt\":\"hold\",\"seed\":7}");
        URI segment;
        try {
            JobChecks.await(render, "running");
            segment = JobChecks.submit(service, "segment", room);
            JobChecks.await(segment, "queued");
            given().get(segment + "/artifacts/classes.png").then().statusCode(404);
            JobChecks.post(service, "segment", room).then().statusCode(429);
        } finally {
            releaseRender.countDown();
        }
        var failed = JobChecks.await(render, "failed");
        assertFalse(failed.jsonPath().getString("error").isBlank());
        given().get(render + "/artifacts/render.png").then().statusCode(404);

        var job = JobChecks.await(segment, "succeeded");
        assertEquals("java-fixture", job.jsonPath().getString("worker.backend"));
        assertEquals(1, job.jsonPath().getInt("worker.pipelineLoads"));
        var counts = JobChecks.countMask(JobChecks.artifact(service, job, "classes.png", "image/png"));
        assertEquals(128 * 288, counts.get("sofa"));
        assertEquals(256 * 288, counts.get("wall"));
        byte[] json = JobChecks.artifact(service, job, "histogram.json", "application/json");
        var histogram = JsonPath.from(new String(json, StandardCharsets.UTF_8));
        assertEquals(384 * 288, histogram.getInt("pixelCount"));
        assertEquals(counts, histogram.getMap("classes", String.class, Integer.class));
        given().get(segment + "/artifacts/render.png").then().statusCode(404);
    }
}
