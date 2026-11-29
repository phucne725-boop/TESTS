package vn.phuc.pscore.auction;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class AuctionListingSearch {

    private static final Map<String, List<String>> ALIASES = Map.of(
            "water bucket",
            List.of("water_bucket", "xô nước", "xo nuoc"),

            "wind charge",
            List.of("wind_charge", "cầu gió", "cau gio"),

            "ender pearl",
            List.of("ender_pearl", "ngọc ender", "ngoc ender"),

            "diamond",
            List.of("diamond", "kim cương", "kim cuong"),

            "netherite ingot",
            List.of("netherite_ingot", "thỏi netherite", "thoi netherite")
    );

    private final String query;

    public AuctionListingSearch(String query) {
        this.query = normalize(query == null ? "" : query);
    }

    public boolean isEmpty() {
        return query.isBlank();
    }

    public boolean matches(AuctionItemData item) {
        if (item == null) {
            return false;
        }

        if (isEmpty()) {
            return true;
        }

        String material = normalize(
                item.getMaterialKey().replace("minecraft:", "")
        );

        if (material.contains(query) || query.contains(material)) {
            return true;
        }

        for (Map.Entry<String, List<String>> entry : ALIASES.entrySet()) {
            String canonical = normalize(entry.getKey());

            boolean queryMatchesAlias =
                    query.equals(canonical)
                    || entry.getValue().stream()
                    .map(AuctionListingSearch::normalize)
                    .anyMatch(alias -> alias.equals(query));

            if (queryMatchesAlias
                    && (material.contains(canonical.replace(" ", "_"))
                    || material.contains(canonical.replace(" ", "")))) {
                return true;
            }
        }

        String materialWords = material.replace("_", " ");

        if (isCloseEnough(query, materialWords)) {
            return true;
        }

        return isCloseEnough(
                query.replace(" ", ""),
                material.replace("_", "")
        );
    }

    private static String normalize(String input) {
        String normalized = Normalizer.normalize(
                input.toLowerCase(Locale.ROOT),
                Normalizer.Form.NFD
        );

        return normalized
                .replaceAll("\\p{M}", "")
                .replace('_', ' ')
                .replaceAll("[^a-z0-9 ]", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private static boolean isCloseEnough(String first, String second) {
        if (first.isBlank() || second.isBlank()) {
            return false;
        }

        if (first.equals(second)) {
            return true;
        }

        int maxDistance = Math.max(
                1,
                Math.min(first.length(), second.length()) / 5
        );

        return levenshtein(first, second) <= maxDistance;
    }

    private static int levenshtein(String first, String second) {
        int[] previous = new int[second.length() + 1];
        int[] current = new int[second.length() + 1];

        for (int j = 0; j <= second.length(); j++) {
            previous[j] = j;
        }

        for (int i = 1; i <= first.length(); i++) {
            current[0] = i;

            for (int j = 1; j <= second.length(); j++) {
                int cost = first.charAt(i - 1) == second.charAt(j - 1)
                        ? 0 : 1;

                current[j] = Math.min(
                        Math.min(
                                current[j - 1] + 1,
                                previous[j] + 1
                        ),
                        previous[j - 1] + cost
                );
            }

            int[] temporary = previous;
            previous = current;
            current = temporary;
        }

        return previous[second.length()];
    }
                 }
