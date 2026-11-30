package vn.phuc.pscore.sell;

import org.bukkit.Material;
import vn.phuc.pscore.economy.Money;

import java.util.Objects;

public final class SellQuoteLine {

    private final Material material;
    private final int amount;
    private final Money unitPrice;
    private final Money totalPrice;

    public SellQuoteLine(
            Material material,
            int amount,
            Money unitPrice
    ) {
        this.material = Objects.requireNonNull(material);
        this.unitPrice = Objects.requireNonNull(unitPrice);

        if (material.isAir()) {
            throw new IllegalArgumentException("AIR cannot be sold.");
        }
        if (amount <= 0) {
            throw new IllegalArgumentException(
                    "Amount must be greater than zero."
            );
        }
        if (unitPrice.isZero()) {
            throw new IllegalArgumentException(
                    "Unit price must be greater than zero."
            );
        }

        this.amount = amount;
        this.totalPrice = Money.of(
                Math.multiplyExact(unitPrice.getAmount(), amount)
        );
    }

    public Material getMaterial() {
        return material;
    }

    public int getAmount() {
        return amount;
    }

    public Money getUnitPrice() {
        return unitPrice;
    }

    public Money getTotalPrice() {
        return totalPrice;
    }
}
