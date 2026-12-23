package com.example.service;

import java.util.ArrayList;
import java.util.List;

import com.example.nlp.TextAnalyzer;
import com.example.nlp.TextAnalyzer.Stats;

import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class AnalysisService {
    private final TextAnalyzer analyzer;
    private final EmbeddingService embeddings;

    public AnalysisService(TextAnalyzer analyzer, EmbeddingService embeddings) {
        this.analyzer = analyzer;
        this.embeddings = embeddings;
    }

    public record Result(Stats stats, double referenceGap, List<String> matches) {
    }

    public Result analyze(String text) {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("Enter English text with at least one word.");
        }
        Stats stats = analyzer.computeStats(text);
        double gap;
        try {
            gap = embeddings.compare(text);
        } catch (RuntimeException e) {
            throw new IllegalStateException("Check that Ollama can load mxbai-embed-large:335m and try again.", e);
        }
        var matches = new ArrayList<String>();
        if (stats.sentences() > 1 && stats.burstiness() < 3) {
            matches.add("Similar sentence lengths");
        }
        if (stats.termHits() > 0) {
            matches.add("Word on the list");
        }
        if (gap > 0) {
            matches.add("Closer to the technology sentence");
        }
        return new Result(stats, gap, List.copyOf(matches));
    }
}
