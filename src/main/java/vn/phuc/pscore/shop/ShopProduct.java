package vn.phuc.pscore.shop;

import org.bukkit.Material;
import vn.phuc.pscore.economy.Money;

import java.util.Objects;

public final class ShopProduct {

    private final String id;
    private final ShopCategory category;
    private final Material material;
    private final String displayName;
    private final Money sellPrice;
    private final Money buyPrice;

    public ShopProduct(
            String id,
            ShopCategory category,
            Material material,
            String displayName,
            Money sellPrice,
            ShopPricingPolicy pricingPolicy
    ) {
        this(
                id,
                category,
                material,
                displayName,
                sellPrice,
                null,
                pricingPolicy
        );
    }

    public ShopProduct(
            String id,
            ShopCategory category,
            Material material,
            String displayName,
            Money sellPrice,
            Money buyPriceOverride,
            ShopPricingPolicy pricingPolicy
    ) {
        this.id = requireText(id, "id");
        this.category = Objects.requireNonNull(category, "category");
        this.material = Objects.requireNonNull(material, "material");
        this.displayName = requireText(displayName, "displayName");
        this.sellPrice = Objects.requireNonNull(sellPrice, "sellPrice");
        Objects.requireNonNull(pricingPolicy, "pricingPolicy");

        if (!material.isItem() || material.isAir()) {
            throw new IllegalArgumentException(
                    "Invalid shop item: " + material
            );
        }

        if (sellPrice.getAmount() < 0) {
            throw new IllegalArgumentException(
                    "Sell price cannot be negative."
            );
        }

        if (buyPriceOverride != null) {
            if (buyPriceOverride.getAmount() <= 0) {
                throw new IllegalArgumentException(
                        "Buy price override must be positive."
                );
            }
            this.buyPrice = buyPriceOverride;
        } else {
            this.buyPrice = pricingPolicy.calculateBuyPrice(sellPrice);
            if (this.buyPrice.isZero()) {
                throw new IllegalArgumentException(
                        "A shop product needs a positive buy price."
                );
            }
        }
    }

    private static String requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(
                    field + " cannot be blank."
            );
        }

        return value.trim();
    }

    public String getId() {
        return id;
    }

    public ShopCategory getCategory() {
        return category;
    }

    public Material getMaterial() {
        return material;
    }

    public String getDisplayName() {
        return displayName;
    }

    public Money getSellPrice() {
        return sellPrice;
    }

    public Money getBuyPrice() {
        return buyPrice;
    }
}
