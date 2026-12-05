
package vn.phuc.pscore.auction;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class AuctionListingSearch {

    private static final Map<String, List<String>> ALIASES =
            Map.ofEntries(
                    Map.entry(
                            "diamond",
                            List.of("kim cuong", "kim cương")
                    ),
                    Map.entry(
                            "diamond block",
                            List.of("khoi kim cuong", "khối kim cương")
                    ),
                    Map.entry(
                            "iron ingot",
                            List.of("thoi sat", "thỏi sắt")
                    ),
                    Map.entry(
                            "gold ingot",
                            List.of("thoi vang", "thỏi vàng")
                    ),
                    Map.entry(
                            "netherite ingot",
                            List.of("thoi netherite", "thỏi netherite")
                    ),
                    Map.entry(
                            "emerald",
                            List.of("ngoc luc bao", "ngọc lục bảo")
                    ),
                    Map.entry(
                            "ender pearl",
                            List.of("ngoc ender", "ngọc ender")
                    ),
                    Map.entry(
                            "water bucket",
                            List.of("xo nuoc", "xô nước")
                    ),
                    Map.entry(
                            "wind charge",
                            List.of("cau gio", "cầu gió")
                    ),
                    Map.entry(
                            "totem of undying",
                            List.of("totem", "vat to bat tu", "vật tổ bất tử")
                    ),
                    Map.entry(
                            "elytra",
                            List.of("canh elytra", "cánh elytra")
                    ),
                    Map.entry(
                            "experience bottle",
                            List.of("chai exp", "lo kinh nghiem", "lọ kinh nghiệm")
                    ),
                    Map.entry(
                            "enchanted golden apple",
                            List.of("gap vang phu phep", "táo vàng phù phép")
                    ),
                    Map.entry(
                            "golden apple",
                            List.of("tao vang", "táo vàng")
                    ),
                    Map.entry(
                            "obsidian",
                            List.of("hac dien thach", "hắc diện thạch")
                    ),
                    Map.entry(
                            "ancient debris",
                            List.of("co dai co", "cổ đại cổ")
                    ),
                    Map.entry(
                            "creeper head",
                            List.of("dau creeper", "đầu creeper")
                    ),
                    Map.entry(
                            "shulker box",
                            List.of("hop shulker", "hộp shulker")
                    ),
                    Map.entry(
                            "nether star",
                            List.of("sao nether")
                    ),
                    Map.entry(
                            "slime ball",
                            List.of("bong nhay", "bóng nhầy")
                    )
            );

    private final String query;

    public AuctionListingSearch(String query) {
        this.query = normalize(
                query == null ? "" : query
        );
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

        String compactMaterial = material.replace(" ", "");
        String compactQuery = query.replace(" ", "");

        if (material.contains(query)
                || query.contains(material)
                || compactMaterial.contains(compactQuery)) {
            return true;
        }

        if (matchesAlias(material)) {
            return true;
        }

        String materialWords = material.replace("_", " ");

        if (isCloseEnough(query, materialWords)) {
            return true;
        }

        if (isCloseEnough(compactQuery, compactMaterial)) {
            return true;
        }

        return matchesQueryTokens(material);
    }

    private boolean matchesAlias(String material) {
        for (Map.Entry<String, List<String>> entry
                : ALIASES.entrySet()) {

            String canonical = normalize(entry.getKey());
            boolean queryMatches = query.equals(canonical)
                    || entry.getValue().stream()
                    .map(AuctionListingSearch::normalize)
                    .anyMatch(alias ->
                            alias.equals(query)
                                    || (alias.length() >= 4
                                    && alias.contains(query))
                    );

            if (!queryMatches) {
                continue;
            }

            String compactCanonical =
                    canonical.replace(" ", "");

            if (material.equals(canonical)
                    || material.contains(canonical)
                    || material.replace(" ", "")
                    .contains(compactCanonical)) {
                return true;
            }
        }

        return false;
    }

    private boolean matchesQueryTokens(String material) {
        String[] tokens = query.split("\\s+");

        if (tokens.length == 0) {
            return false;
        }

        for (String token : tokens) {
            if (token.length() < 2) {
                continue;
            }

            boolean found = material.contains(token);

            if (!found) {
                for (String materialToken : material.split("\\s+")) {
                    if (isCloseEnough(token, materialToken)) {
                        found = true;
                        break;
                    }
                }
            }

            if (!found) {
                return false;
            }
        }

        return true;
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

    private static boolean isCloseEnough(
            String first,
            String second
    ) {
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

    private static int levenshtein(
            String first,
            String second
    ) {
        int[] previous = new int[second.length() + 1];
        int[] current = new int[second.length() + 1];

        for (int column = 0;
             column <= second.length();
             column++) {
            previous[column] = column;
        }

        for (int row = 1; row <= first.length(); row++) {
            current[0] = row;

            for (int column = 1;
                 column <= second.length();
                 column++) {

                int cost = first.charAt(row - 1)
                        == second.charAt(column - 1)
                        ? 0
                        : 1;

                current[column] = Math.min(
                        Math.min(
                                current[column - 1] + 1,
                                previous[column] + 1
                        ),
                        previous[column - 1] + cost
                );
            }

            int[] temporary = previous;
            previous = current;
            current = temporary;
        }

        return previous[second.length()];
    }
}
