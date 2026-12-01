package vn.phuc.pscore.sell;

import org.bukkit.Material;

import java.util.Locale;
import java.util.Optional;

public final class SellMaterialResolver {

    private SellMaterialResolver() {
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
