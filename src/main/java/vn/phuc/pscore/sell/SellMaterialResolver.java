package vn.phuc.pscore.sell;

import org.bukkit.Material;

import java.util.Locale;
import java.util.Optional;

public final class SellMaterialResolver {

    private SellMaterialResolver() {
    }

    public static String displayName(Material material) {
        if (material == null) {
            return "Unknown";
        }

        String[] words = material.name().toLowerCase(Locale.ROOT).split("_");
        StringBuilder result = new StringBuilder();

        for (String word : words) {
            if (word.isEmpty()) {
                continue;
            }
            if (result.length() > 0) {
                result.append(' ');
            }
            result.append(Character.toUpperCase(word.charAt(0)))
                    .append(word.substring(1));
        }

        return result.toString();
    }

    public static Optional<Material> resolve(String input) {
        if (input == null || input.isBlank()) {
            return Optional.empty();
        }

        String normalized = input.trim()
                .toUpperCase(Locale.ROOT)
                .replace(' ', '_')
                .replace('-', '_');

        if (normalized.startsWith("MINECRAFT:")) {
            normalized = normalized.substring("MINECRAFT:".length());
        }

        Material material = Material.matchMaterial(normalized);

        if (material == null || material.isAir() || !material.isItem()) {
            return Optional.empty();
        }

        return Optional.of(material);
    }
}
