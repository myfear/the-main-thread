package com.themainthread.jeveration;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.imageio.ImageIO;

import io.restassured.response.Response;

final class JobChecks {
    static final List<String> LABELS = List.of("bed", "books", "ceiling", "chair", "floor", "furniture", "objects",
            "picture", "sofa", "table", "tv", "wall", "window");

    private JobChecks() {
    }

    static Response post(URI service, String operation, String json) {
        return given().contentType("application/json").body(json).post(service.resolve("/jobs/" + operation));
    }

    static URI submit(URI service, String operation, String json) {
        var response = post(service, operation, json).then().statusCode(202).extract().response();
        URI location = service.resolve(response.header("Location"));
        assertEquals("/jobs/" + response.jsonPath().getString("id"), location.getPath());
        return location;
    }

    static Response await(URI location, String expected) throws InterruptedException {
        long start = System.nanoTime();
        while (Duration.ofNanos(System.nanoTime() - start).toSeconds() < 90) {
            Response job = given().get(location).then().statusCode(200).extract().response();
            assertEquals("/jobs/" + job.jsonPath().getString("id"), location.getPath());
            String status = job.jsonPath().getString("status");
            if (status.equals(expected)) {
                return job;
            }
            assertTrue(status.equals("queued") || status.equals("running"), job::asString);
            Thread.sleep(100);
        }
        return fail("Timed out waiting for " + expected + " at " + location);
    }

    static byte[] artifact(URI service, Response job, String name, String contentType) throws Exception {
        Map<String, Object> metadata = job.jsonPath().getMap("artifacts.find { it.name == '" + name + "' }");
        assertNotNull(metadata, job::asString);
        String url = (String) metadata.get("url");
        assertEquals("/jobs/" + job.jsonPath().getString("id") + "/artifacts/" + name, URI.create(url).getPath());
        assertEquals(contentType, metadata.get("mediaType"));
        byte[] bytes = given().get(service.resolve(url)).then().statusCode(200).contentType(contentType)
                .extract().asByteArray();
        assertEquals(metadata.get("sha256"), HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)));
        if ("image/png".equals(contentType)) {
            assertEquals("89504e470d0a1a0a", HexFormat.of().formatHex(bytes, 0, 8));
            var image = ImageIO.read(new ByteArrayInputStream(bytes));
            assertNotNull(image);
            assertEquals(metadata.get("width"), image.getWidth());
            assertEquals(metadata.get("height"), image.getHeight());
        }
        return bytes;
    }

    static Map<String, Integer> countMask(byte[] png) throws Exception {
        var image = ImageIO.read(new ByteArrayInputStream(png));
        assertEquals(384, image.getWidth());
        assertEquals(288, image.getHeight());
        var raster = image.getRaster();
        assertEquals(1, raster.getNumBands());
        assertEquals(8, raster.getSampleModel().getSampleSize(0));
        Map<String, Integer> counts = new LinkedHashMap<>();
        LABELS.forEach(label -> counts.put(label, 0));
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                String label = LABELS.get(raster.getSample(x, y, 0));
                counts.merge(label, 1, Integer::sum);
            }
        }
        return counts;
    }
}
