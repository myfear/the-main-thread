package com.themainthread.mcp;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import io.quarkiverse.mcp.server.ToolCallException;

final class OperationCatalog {
    private static final List<Operation> OPERATIONS = List.of(
            new Operation("delivery_proof", "Read the proof of delivery and signature recipient.", "trackingId",
                    Map.of("PKG-1042", "Signed for at the receiving desk by J. Weber.")),
            new Operation("temperature_history", "Read the recorded shipment temperature range.", "trackingId",
                    Map.of("PKG-1042", "3.2 to 4.1 degrees Celsius during transit.")),
            new Operation("customs_hold", "Check the shipment customs hold and release reason.", "trackingId",
                    Map.of("PKG-1042", "Released by customs. No hold remains.")),
            new Operation("depot_cutoff", "Read the last collection time at a depot.", "depot",
                    Map.of("BER", "Last collection at 17:00 Europe/Berlin.")));

    private OperationCatalog() {
    }

    static List<Map<String, Object>> search(String query) {
        if (query == null || query.length() > 160) {
            throw new ToolCallException("Supply a query of up to 160 characters containing a word.");
        }
        Set<String> terms = words(query);
        if (terms.isEmpty()) {
            throw new ToolCallException("Supply at least one search term.");
        }
        return OPERATIONS.stream()
                .map(operation -> new Match(operation, operation.terms().stream().filter(terms::contains).count()))
                .filter(match -> match.score() > 0)
                .sorted(Comparator.comparingLong(Match::score).reversed().thenComparing(match -> match.operation().name()))
                .limit(2)
                .map(match -> match.operation().descriptor())
                .toList();
    }

    static Operation named(String name) {
        return OPERATIONS.stream().filter(operation -> operation.name().equals(name)).findFirst()
                .orElseThrow(() -> new ToolCallException("Unknown specialist operation."));
    }

    private static Set<String> words(String text) {
        return Arrays.stream(text.toLowerCase(Locale.ROOT).split("[^a-z0-9]+"))
                .filter(word -> !word.isEmpty()).collect(Collectors.toUnmodifiableSet());
    }

    private record Match(Operation operation, long score) {
    }

    record Operation(String name, String description, String argument, Map<String, String> records, Set<String> terms) {
        Operation(String name, String description, String argument, Map<String, String> records) {
            this(name, description, argument, records, words(name + " " + description + " " + argument));
        }

        Map<String, Object> descriptor() {
            return Map.of("name", name, "description", description,
                    "inputSchema", Map.of("type", "object", "required", List.of(argument),
                            "properties", Map.of(argument, Map.of("type", "string", "minLength", 1)),
                            "additionalProperties", false));
        }

        String run(Map<String, Object> arguments) {
            if (arguments == null || !arguments.keySet().equals(Set.of(argument))
                    || !(arguments.get(argument) instanceof String value) || value.isEmpty()) {
                throw new ToolCallException("Supply exactly one nonempty string named " + argument + ".");
            }
            String record = records.get(value);
            if (record == null) {
                throw new ToolCallException("No record for this " + argument + ".");
            }
            return record;
        }
    }
}
