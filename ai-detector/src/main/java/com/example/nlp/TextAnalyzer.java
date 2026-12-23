package com.example.nlp;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

import org.apache.commons.math3.stat.descriptive.DescriptiveStatistics;

import jakarta.enterprise.context.ApplicationScoped;
import opennlp.tools.sentdetect.SentenceDetectorME;
import opennlp.tools.sentdetect.SentenceModel;
import opennlp.tools.tokenize.SimpleTokenizer;

@ApplicationScoped
public class TextAnalyzer {
    private static final String MODEL = "/opennlp-en-ud-ewt-sentence-1.3-2.5.4.bin";
    private static final Set<String> TERMS = Set.of("overall", "moreover", "additionally", "furthermore",
            "consequently", "nevertheless", "therefore", "thus", "hence", "indeed", "notably",
            "crucial", "paramount", "essential", "vital", "significant", "important", "delve", "explore",
            "navigate", "unveil", "unravel", "comprehensive", "intricate", "complexities", "nuances",
            "facets", "realm", "landscape", "tapestry", "mosaic", "journey", "endeavor", "pursuit", "quest");

    private final SentenceModel model;

    public TextAnalyzer() throws IOException {
        try (var stream = TextAnalyzer.class.getResourceAsStream(MODEL)) {
            if (stream == null) {
                throw new IOException("Missing English sentence model " + MODEL);
            }
            model = new SentenceModel(stream);
        }
    }

    public record Stats(int sentences, int words, double meanLength, double burstiness,
            double lexicalDiversity, long termHits) {
    }

    public Stats computeStats(String text) {
        var lengths = new DescriptiveStatistics();
        var words = new ArrayList<String>();
        for (String sentence : new SentenceDetectorME(model).sentDetect(text)) {
            var tokens = Arrays.stream(SimpleTokenizer.INSTANCE.tokenize(sentence))
                    .filter(token -> token.codePoints().anyMatch(Character::isLetter))
                    .map(token -> token.toLowerCase(Locale.ROOT))
                    .toList();
            if (!tokens.isEmpty()) {
                lengths.addValue(tokens.size());
                words.addAll(tokens);
            }
        }
        if (words.isEmpty()) {
            throw new IllegalArgumentException("Enter English text with at least one word.");
        }
        double diversity = (double) new HashSet<>(words).size() / words.size();
        long hits = words.stream().filter(TERMS::contains).count();
        return new Stats((int) lengths.getN(), words.size(), lengths.getMean(),
                lengths.getStandardDeviation(), diversity, hits);
    }
}
