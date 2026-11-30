package vn.phuc.pscore.sell;

import org.bukkit.Material;
import vn.phuc.pscore.economy.Money;

import java.util.Objects;

public final class SellPriceEntry {

    private final Material material;
    private final Money unitPrice;
    private final boolean enabled;
    private final long updatedAt;

    public SellPriceEntry(
            Material material,
            Money unitPrice,
            boolean enabled,
            long updatedAt
    ) {
        this.material = Objects.requireNonNull(material);
        this.unitPrice = Objects.requireNonNull(unitPrice);

        if (material.isAir()) {
            throw new IllegalArgumentException("AIR cannot be sold.");
        }
        if (updatedAt < 0) {
            throw new IllegalArgumentException("Invalid update timestamp.");
        }
        if (enabled && unitPrice.isZero()) {
            throw new IllegalArgumentException(
                    "An enabled sell price must be greater than zero."
            );
        }

        this.enabled = enabled;
        this.updatedAt = updatedAt;
    }

    public Material getMaterial() {
        return material;
    }

    public Money getUnitPrice() {
        return unitPrice;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public long getUpdatedAt() {
        return updatedAt;
    }

    public boolean isSellable() {
        return enabled && !unitPrice.isZero();
    }
}
