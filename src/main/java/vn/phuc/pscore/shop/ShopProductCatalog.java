package vn.phuc.pscore.shop;

import org.bukkit.Material;
import vn.phuc.pscore.economy.Money;
import vn.phuc.pscore.sell.SellPriceCatalog;
import vn.phuc.pscore.sell.SellPriceEntry;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.StringJoiner;

/** Builds Shop products only from configured, enabled Sell prices. */
public final class ShopProductCatalog {

    private static final List<Material> PVP_CRYSTAL_ORDER = List.of(
            Material.OBSIDIAN,
            Material.END_CRYSTAL,
            Material.RESPAWN_ANCHOR,
            Material.GLOWSTONE,
            Material.GOLDEN_APPLE,
            Material.ENDER_PEARL,
            Material.TOTEM_OF_UNDYING,
            Material.EXPERIENCE_BOTTLE,
            Material.SHIELD
    );

    // Only fish that can actually be eaten are placed in Food.
    private static final List<Material> FOOD_FISH_ORDER = List.of(
            Material.COD,
            Material.SALMON,
            Material.COOKED_COD,
            Material.COOKED_SALMON,
            Material.PUFFERFISH
    );

    private final SellPriceCatalog sellPrices;
    private final ShopPricingPolicy pricing = new ShopPricingPolicy();

    public ShopProductCatalog(SellPriceCatalog sellPrices) {
        this.sellPrices = Objects.requireNonNull(
                sellPrices,
                "sellPrices"
        );
    }

    public List<ShopProduct> get(ShopCategory category) {
        Objects.requireNonNull(category, "category");

        Map<Material, SellPriceEntry> configured = configuredPrices();

        if (category == ShopCategory.PVP_CRYSTAL) {
            return productsInOrder(
                    PVP_CRYSTAL_ORDER,
                    configured,
                    category
            );
        }

        if (category == ShopCategory.FOOD) {
            return productsInOrder(
                    FOOD_FISH_ORDER,
                    configured,
                    category
            );
        }

        if (category == ShopCategory.QUICK_BUY) {
            return quickBuyProducts(configured);
        }

        List<ShopProduct> products = new ArrayList<>();

        for (SellPriceEntry entry : configured.values()) {
            if (classify(entry.getMaterial()) == category) {
                products.add(create(entry, category));
            }
        }

        products.sort(
                Comparator.comparing(ShopProduct::getDisplayName)
        );

        return List.copyOf(products);
    }

    private Map<Material, SellPriceEntry> configuredPrices() {
        Map<Material, SellPriceEntry> result =
                new EnumMap<>(Material.class);

        Collection<SellPriceEntry> entries = sellPrices.getAll();

        for (SellPriceEntry entry : entries) {
            if (entry != null && entry.isSellable()) {
                result.put(entry.getMaterial(), entry);
            }
        }

        return result;
    }

    private List<ShopProduct> productsInOrder(
            List<Material> order,
            Map<Material, SellPriceEntry> configured,
            ShopCategory category
    ) {
        List<ShopProduct> products = new ArrayList<>();

        for (Material material : order) {
            SellPriceEntry entry = configured.get(material);

            if (entry != null) {
                products.add(create(entry, category));
            }
        }

        return List.copyOf(products);
    }

    private List<ShopProduct> quickBuyProducts(
            Map<Material, SellPriceEntry> configured
    ) {
        List<ShopProduct> products = new ArrayList<>();

        for (SellPriceEntry entry : configured.values()) {
            ShopCategory actualCategory =
                    classify(entry.getMaterial());

            if (actualCategory != null) {
                products.add(
                        create(entry, ShopCategory.QUICK_BUY)
                );
            }
        }

        products.sort(
                Comparator.comparing(ShopProduct::getDisplayName)
        );

        return List.copyOf(products);
    }

    private ShopProduct create(
            SellPriceEntry entry,
            ShopCategory category
    ) {
        Material material = entry.getMaterial();
        Money sellPrice = entry.getUnitPrice();

        return new ShopProduct(
                material.name(),
                category,
                material,
                niceName(material),
                sellPrice,
                pricing
        );
    }

    private ShopCategory classify(Material material) {
        if (PVP_CRYSTAL_ORDER.contains(material)) {
            return ShopCategory.PVP_CRYSTAL;
        }

        String name = material.name();

        if (name.contains("NETHER")
                || name.contains("BASALT")
                || name.contains("BLACKSTONE")
                || name.contains("CRIMSON")
                || name.contains("WARPED")
                || name.contains("GLOWSTONE")
                || name.contains("MAGMA")
                || name.contains("SOUL_")) {
            return ShopCategory.NETHER;
        }

        if (name.contains("END_")
                || name.startsWith("ENDER_")
                || name.startsWith("PURPUR")
                || name.contains("CHORUS")
                || name.contains("SHULKER")
                || name.contains("ELYTRA")
                || name.contains("DRAGON")) {
            return ShopCategory.END;
        }

        if (FOOD_FISH_ORDER.contains(material)) {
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
            if (!word.isEmpty()) {
                joiner.add(
                        Character.toUpperCase(word.charAt(0))
                                + word.substring(1)
                );
            }
        }

        return joiner.toString();
    }
            }
