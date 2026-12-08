package com.themainthread.jeveration;

import java.awt.image.BufferedImage;
import java.awt.image.Raster;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;

import jakarta.enterprise.context.ApplicationScoped;

import tools.jackson.databind.ObjectMapper;

@ApplicationScoped
class ResultArtifacts {
    private static final List<String> NYU13 = List.of("bed", "books", "ceiling", "chair", "floor", "furniture",
            "objects", "picture", "sofa", "table", "tv", "wall", "window");
    private final ObjectMapper json;

    ResultArtifacts(ObjectMapper json) {
        this.json = json;
    }

    List<Artifact> inspect(UUID jobId, JobRequest.Operation operation, byte[] png) throws IOException {
        var image = readPng(operation, png);
        var imageFile = artifact(jobId, operation.pngName, "image/png", image.getWidth(), image.getHeight(), png);
        if (operation == JobRequest.Operation.RENDER) {
            return List.of(imageFile);
        }
        byte[] counts = json.writeValueAsBytes(histogram(image.getRaster()));
        return List.of(imageFile, artifact(jobId, "histogram.json", "application/json", null, null, counts));
    }

    private static BufferedImage readPng(JobRequest.Operation operation, byte[] png) throws IOException {
        // IHDR stores bit depth and color type at offsets 24 and 25. An indexed PNG stores palette indices.
        int colorType = operation == JobRequest.Operation.RENDER ? 2 : 0;
        if (png.length < 33 || png[24] != 8 || png[25] != colorType) {
            throw new IOException("Unexpected PNG bit depth or color type for " + operation.path);
        }
        var reader = ImageIO.getImageReadersByFormatName("png").next();
        try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(png))) {
            reader.setInput(input, true, true);
            if (reader.getWidth(0) != operation.width || reader.getHeight(0) != operation.height) {
                throw new IOException("Expected a " + operation.width + " x " + operation.height + " PNG");
            }
            var image = reader.read(0);
            int bands = operation == JobRequest.Operation.RENDER ? 3 : 1;
            if (image.getRaster().getNumBands() != bands) {
                throw new IOException("Unexpected PNG channel count");
            }
            return image;
        } finally {
            reader.dispose();
        }
    }

    private static Histogram histogram(Raster raster) throws IOException {
        int[] counts = new int[NYU13.size()];
        for (int y = 0; y < raster.getHeight(); y++) {
            for (int x = 0; x < raster.getWidth(); x++) {
                int id = raster.getSample(x, y, 0);
                if (id >= counts.length) {
                    throw new IOException("Unknown NYU13 class ID " + id + " at " + x + ", " + y);
                }
                counts[id]++;
            }
        }
        Map<String, Integer> classes = new LinkedHashMap<>();
        int total = 0;
        for (int i = 0; i < counts.length; i++) {
            classes.put(NYU13.get(i), counts[i]);
            total += counts[i];
        }
        if (total != raster.getWidth() * raster.getHeight()) {
            throw new IOException("Class counts do not cover the image");
        }
        return new Histogram(raster.getWidth(), raster.getHeight(), total, classes);
    }

    private static Artifact artifact(UUID jobId, String name, String mediaType, Integer width, Integer height, byte[] bytes) {
        try {
            var hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
            var url = "/jobs/" + jobId + "/artifacts/" + name;
            return new Artifact(new Info(name, url, mediaType, hash, width, height), bytes);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    record Histogram(int width, int height, int pixelCount, Map<String, Integer> classes) {
    }

    record Info(String name, String url, String mediaType, String sha256, Integer width, Integer height) {
    }

    record Artifact(Info info, byte[] bytes) {
    }
}
