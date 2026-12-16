package com.themainthread.quote;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public final class Pricing {
    private static final Pattern POSTAL_CODE = Pattern.compile("[0-9]{5}");
    private static final Comparator<Rate> CHEAPEST = Comparator.comparingInt(Rate::baseCents)
            .thenComparingInt(rate -> rate.service().days())
            .thenComparing(Rate::carrier)
            .thenComparing(rate -> rate.service().name());

    private final List<Rate> rates = buildRates();
    private final Map<Integer, List<Rate>> byPrefix;

    public Pricing(String strategy) {
        byPrefix = switch (strategy) {
            case "scan" -> Map.of();
            case "indexed" -> rates.stream().collect(Collectors.groupingBy(Rate::prefix));
            default -> throw new IllegalArgumentException("Unknown pricing strategy: " + strategy);
        };
    }

    public Optional<Quote> quote(QuoteRequest request) {
        if (request == null || request.postalCode() == null || !POSTAL_CODE.matcher(request.postalCode()).matches()
                || request.weightGrams() < 1 || request.maxDeliveryDays() < 1 || request.maxDeliveryDays() > 5) {
            throw new IllegalArgumentException("Expected a five-digit postal code, positive weight and 1 to 5 days");
        }

        int prefix = Integer.parseInt(request.postalCode(), 0, 2, 10);
        List<Rate> candidates = byPrefix.getOrDefault(prefix, rates);
        Rate best = null;
        for (Rate rate : candidates) {
            if (rate.prefix() != prefix || request.weightGrams() > rate.maxGrams()
                    || rate.service().days() > request.maxDeliveryDays()) {
                continue;
            }
            if (best == null || CHEAPEST.compare(rate, best) < 0) {
                best = rate;
            }
        }
        if (best == null) {
            return Optional.empty();
        }

        // All carriers charge the same surcharge per started kilogram.
        int surcharge = 25 * Math.ceilDiv(request.weightGrams(), 1_000);
        return Optional.of(new Quote(best.carrier(), best.service().name(), best.baseCents() + surcharge,
                best.service().days()));
    }

    private static List<Rate> buildRates() {
        List<String> carriers = List.of("ZipPost", "ParcelHop", "RoadRunner", "BoxLine", "SwiftShip");
        List<Service> services = List.of(new Service("EXPRESS", 1, 300), new Service("STANDARD", 2, 0),
                new Service("ECONOMY", 3, -50), new Service("SAVER", 5, -75));
        List<Integer> weightLimits = List.of(500, 2_000, 5_000, 10_000, 20_000);
        List<Rate> rates = new ArrayList<>();
        for (int prefix = 0; prefix < 100; prefix++) {
            for (int carrier = 0; carrier < carriers.size(); carrier++) {
                int zoneFee = 40 * ((prefix + carrier) % 4);
                for (Service service : services) {
                    for (int limit : weightLimits) {
                        int base = 399 + zoneFee + service.feeCents() + limit / 20;
                        rates.add(new Rate(prefix, carriers.get(carrier), service, limit, base));
                    }
                }
            }
        }
        return List.copyOf(rates);
    }

    private record Service(String name, int days, int feeCents) {
    }

    private record Rate(int prefix, String carrier, Service service, int maxGrams, int baseCents) {
    }
}
