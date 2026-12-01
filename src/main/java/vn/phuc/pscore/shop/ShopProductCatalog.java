package vn.phuc.pscore.shop;

import org.bukkit.Material;
import vn.phuc.pscore.sell.SellPriceCatalog;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.StringJoiner;

public final class ShopProductCatalog {

    private final SellPriceCatalog sellPrices;
    private final ShopPricingPolicy pricing = new ShopPricingPolicy();

    public ShopProductCatalog(SellPriceCatalog sellPrices) {
        this.sellPrices = Objects.requireNonNull(sellPrices);
    }

    public List<ShopProduct> get(ShopCategory category) {
        List<ShopProduct> products = new ArrayList<>();

        for (var entry : sellPrices.getAll()) {
            if (!entry.isSellable()) {
                continue;
            }

            Material material = entry.getMaterial();
            ShopCategory productCategory = classify(material);

            if (productCategory != category) {
                continue;
            }

            try {
                products.add(
                        new ShopProduct(
                                material.name(),
                                productCategory,
                                material,
                                niceName(material),
                                entry.getUnitPrice(),
                                pricing
                        )
                );
            } catch (IllegalArgumentException ignored) {
                // Ignore products with invalid or zero sell prices.
            }
        }

        products.sort(
                Comparator.comparing(ShopProduct::getDisplayName)
        );

        return List.copyOf(products);
    }

    private ShopCategory classify(Material material) {
        String name = material.name();

        if (
                name.contains("NETHER")
                        || name.contains("BASALT")
                        || name.contains("BLACKSTONE")
                        || name.contains("CRIMSON")
                        || name.contains("WARPED")
                        || name.contains("GLOWSTONE")
                        || name.contains("MAGMA")
                        || name.contains("SOUL_")
        ) {
            return ShopCategory.NETHER;
        }

        if (
                name.contains("END_")
                        || name.startsWith("ENDER_")
                        || name.startsWith("PURPUR")
                        || name.contains("CHORUS")
                        || name.contains("SHULKER")
                        || name.contains("ELYTRA")
                        || name.contains("DRAGON")
        ) {
            return ShopCategory.END;
        }

        if (
                name.contains("SWORD")
                        || name.contains("HELMET")
                        || name.contains("CHESTPLATE")
                        || name.contains("LEGGINGS")
                        || name.contains("BOOTS")
                        || name.contains("SHIELD")
                        || name.contains("BOW")
                        || name.contains("CROSSBOW")
                        || name.contains("TRIDENT")
                        || name.contains("MACE")
                        || name.contains("TOTEM")
                        || name.contains("ARROW")
                        || name.contains("HORSE_ARMOR")
        ) {
            return ShopCategory.GEAR;
        }

        if (
                name.contains("PICKAXE")
                        || name.contains("AXE")
                        || name.contains("SHOVEL")
                        || name.contains("HOE")
                        || name.contains("SHEARS")
                        || name.contains("FLINT_AND_STEEL")
                        || name.contains("FISHING_ROD")
                        || name.contains("COMPASS")
                        || name.contains("CLOCK")
                        || name.contains("BUCKET")
                        || name.contains("ANVIL")
                        || name.contains("SMITHING")
                        || name.contains("ENCHANTING")
        ) {
            return ShopCategory.TOOL;
        }

        if (
                material.isEdible()
                        || name.contains("SEEDS")
                        || name.contains("WHEAT")
                        || name.contains("CARROT")
                        || name.contains("POTATO")
                        || name.contains("MUSHROOM")
                        || name.contains("SUGAR")
                        || name.contains("HONEY")
                        || name.contains("KELP")
                        || name.contains("CAKE")
                        || name.contains("PUMPKIN_PIE")
        ) {
            return ShopCategory.FOOD;
        }

        return null;
    }

    private String niceName(Material material) {
        String[] words = material.name()
                .toLowerCase(Locale.ROOT)
                .split("_");

        StringJoiner joiner = new StringJoiner(" ");

        for (String word : words) {
            joiner.add(
                    Character.toUpperCase(word.charAt(0))
                            + word.substring(1)
            );
        }

        return joiner.toString();
    }
}
