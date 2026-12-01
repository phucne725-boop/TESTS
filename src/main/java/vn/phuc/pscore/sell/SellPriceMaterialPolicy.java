package vn.phuc.pscore.sell;

import org.bukkit.Material;

import java.util.Objects;

public final class SellPriceMaterialPolicy {

    public Validation validate(Material material) {
        Objects.requireNonNull(material, "material");

        if (material.isAir()) {
            return Validation.reject("AIR cannot be sold.");
        }

        if (!material.isItem()) {
            return Validation.reject(
                    "Material is not an inventory item."
            );
        }

        if (material.getMaxStackSize() < 1) {
            return Validation.reject(
                    "Material has an invalid stack size."
            );
        }

        return Validation.accept();
    }

    public record Validation(
            boolean allowed,
            String reason
    ) {
        public static Validation accept() {
            return new Validation(true, "");
        }

        public static Validation reject(String reason) {
            return new Validation(false, reason);
        }
    }
}
