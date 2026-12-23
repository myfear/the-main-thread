package com.example.service;

import java.util.List;

import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.store.embedding.CosineSimilarity;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class EmbeddingService {
    public static final String OCEAN = "A deeply personal reflection on growing up by the ocean.";
    public static final String TECHNOLOGY = "This article highlights the importance of artificial intelligence in modern society.";

    private final EmbeddingModel model;

    public EmbeddingService(EmbeddingModel model) {
        this.model = model;
    }

    public double compare(String text) {
        var segments = List.of(TextSegment.from(text), TextSegment.from(OCEAN), TextSegment.from(TECHNOLOGY));
        var vectors = model.embedAll(segments).content();
        double ocean = CosineSimilarity.between(vectors.get(0), vectors.get(1));
        double technology = CosineSimilarity.between(vectors.get(0), vectors.get(2));
        return technology - ocean;
    }
}
