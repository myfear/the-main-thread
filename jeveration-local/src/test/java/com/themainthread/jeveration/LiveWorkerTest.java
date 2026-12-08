package com.themainthread.jeveration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import io.restassured.path.json.JsonPath;

@EnabledIfSystemProperty(named = "jeveration.live", matches = "true")
class LiveWorkerTest {
    @Test
    void rendersAndSegmentsWithOneResidentMlxWorker() throws Exception {
        URI service = URI.create(System.getProperty("jeveration.url", "http://127.0.0.1:8080"));
        var render = JobChecks.await(JobChecks.submit(service, "render", """
                {"prompt":"A stone cottage with a thatched roof and a flower garden in the countryside.","seed":0}
                """), "succeeded");
        var segment = JobChecks.await(JobChecks.submit(service, "segment", """
                {"assetId":"room-1"}
                """), "succeeded");

        assertEquals("render", render.jsonPath().getString("operation"));
        assertEquals("segment", segment.jsonPath().getString("operation"));
        assertFalse(render.jsonPath().getString("worker.instance").isBlank());
        assertEquals("mlx-metal", render.jsonPath().getString("worker.backend"));
        assertEquals("90cca091e164871e6976872f093988bad825a84e", render.jsonPath().getString("worker.checkpointRevision"));
        assertEquals(1, render.jsonPath().getInt("worker.pipelineLoads"));
        assertEquals(render.jsonPath().getMap("worker"), segment.jsonPath().getMap("worker"));

        byte[] png = JobChecks.artifact(service, render, "render.png", "image/png");
        var image = ImageIO.read(new ByteArrayInputStream(png));
        assertEquals(512, image.getWidth());
        assertEquals(512, image.getHeight());
        assertEquals(3, image.getRaster().getNumBands());

        byte[] mask = JobChecks.artifact(service, segment, "classes.png", "image/png");
        byte[] json = JobChecks.artifact(service, segment, "histogram.json", "application/json");
        var histogram = JsonPath.from(new String(json, StandardCharsets.UTF_8));
        var counts = JobChecks.countMask(mask);
        assertEquals(384, histogram.getInt("width"));
        assertEquals(288, histogram.getInt("height"));
        assertEquals(384 * 288, histogram.getInt("pixelCount"));
        assertEquals(counts, histogram.getMap("classes", String.class, Integer.class));

        Path output = Files.createDirectories(Path.of("target", "live-results"));
        Files.write(output.resolve("render.png"), png);
        Files.write(output.resolve("classes.png"), mask);
        Files.write(output.resolve("histogram.json"), json);
        Files.writeString(output.resolve("render-job.json"), render.asString());
        Files.writeString(output.resolve("segment-job.json"), segment.asString());
    }
}
