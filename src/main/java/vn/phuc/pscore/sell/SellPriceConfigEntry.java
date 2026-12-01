package vn.phuc.pscore.sell;

import org.bukkit.Material;
import vn.phuc.pscore.economy.Money;

import java.util.Objects;

public record SellPriceConfigEntry(
        Material material,
        Money price
) {
    public SellPriceConfigEntry {
        Objects.requireNonNull(material, "material");
        Objects.requireNonNull(price, "price");

        if (material.isAir() || !material.isItem()) {
            throw new IllegalArgumentException(
                    "Only non-air item materials can have sell prices."
            );
        }
    }
}
