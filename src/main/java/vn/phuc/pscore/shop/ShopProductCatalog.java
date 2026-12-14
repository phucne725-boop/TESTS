package vn.phuc.pscore.shop;

import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;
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

/** Creates Shop products from sell prices plus explicit Shop-only prices. */
public final class ShopProductCatalog {

    private static final List<Material> PVP_ORDER = List.of(
            Material.DIAMOND_SWORD,
            Material.MACE,
            Material.WIND_CHARGE,
            Material.GOLDEN_APPLE,
            Material.ENDER_PEARL,
            Material.TOTEM_OF_UNDYING,
            Material.SHIELD,
            Material.POTION,
            Material.EXPERIENCE_BOTTLE
    );

    private static final List<Material> NETHER_ORDER = List.of(
            Material.BLAZE_ROD,
            Material.NETHER_WART,
            Material.MAGMA_CREAM,
            Material.GLOWSTONE_DUST,
            Material.GHAST_TEAR,
            Material.QUARTZ,
            Material.NETHERRACK,
            Material.MAGMA_BLOCK,
            Material.GLOWSTONE
    );

    private static final List<Material> FOOD_ORDER = List.of(
            Material.BAKED_POTATO,
            Material.SWEET_BERRIES,
            Material.MELON_SLICE,
            Material.CARROT,
            Material.APPLE,
            Material.COOKED_COD,
            Material.COOKED_SALMON,
            Material.GOLDEN_CARROT,
            Material.GOLDEN_APPLE
    );

    private static final List<Material> END_ORDER = List.of(
            Material.ENDER_CHEST,
            Material.ENDER_PEARL,
            Material.END_STONE,
            Material.END_CRYSTAL,
            Material.END_ROD,
            Material.ENDER_EYE,
            Material.CHORUS_FLOWER,
            Material.CHORUS_FRUIT,
            Material.PURPUR_BLOCK
    );

    private final SellPriceCatalog sellPrices;
    private final FileConfiguration config;
    private final ShopPricingPolicy pricing = new ShopPricingPolicy();

    public ShopProductCatalog(
            SellPriceCatalog sellPrices,
            FileConfiguration config
    ) {
        this.sellPrices = Objects.requireNonNull(sellPrices, "sellPrices");
        this.config = Objects.requireNonNull(config, "config");
    }

    public List<ShopProduct> get(ShopCategory category) {
        Objects.requireNonNull(category, "category");

        if (category == ShopCategory.COMING_SOON) {
            return List.of();
        }

        Map<Material, SellPriceEntry> configured = configuredPrices();
        List<Material> order = switch (category) {
            case MACE_SWORD_PVP -> PVP_ORDER;
            case NETHER -> NETHER_ORDER;
            case FOOD -> FOOD_ORDER;
            case END -> END_ORDER;
            case COMING_SOON -> List.of();
        };

        return productsInOrder(order, configured, category);
    }

    public List<ShopProduct> getAll() {
        List<ShopProduct> products = new ArrayList<>();

        for (ShopCategory category : ShopCategory.values()) {
            if (category != ShopCategory.COMING_SOON) {
                products.addAll(get(category));
            }
        }

        products.sort(Comparator.comparing(ShopProduct::getDisplayName));
        return List.copyOf(products);
    }

    private Map<Material, SellPriceEntry> configuredPrices() {
        Map<Material, SellPriceEntry> result = new EnumMap<>(Material.class);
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
        List<ShopProduct> products = new ArrayList<>(order.size());

        for (Material material : order) {
            SellPriceEntry entry = configured.get(material);
            Money override = buyPriceOverride(material);

            if (entry != null) {
                products.add(create(entry, category, override));
            } else if (override != null) {
                products.add(new ShopProduct(
                        material.name(),
                        category,
                        material,
                        niceName(material),
                        Money.ZERO,
                        override,
                        pricing
                ));
            }
        }

        return List.copyOf(products);
    }

    private ShopProduct create(
            SellPriceEntry entry,
            ShopCategory category,
            Money buyPriceOverride
    ) {
        Material material = entry.getMaterial();

        return new ShopProduct(
                material.name(),
                category,
                material,
                niceName(material),
                entry.getUnitPrice(),
                buyPriceOverride,
                pricing
        );
    }

    private Money buyPriceOverride(Material material) {
        String path = "shop.buy-prices." + material.name();
        if (!config.contains(path)) {
            return null;
        }

        long amount = config.getLong(path, 0L);
        return amount > 0 ? Money.of(amount) : null;
    }

    private String niceName(Material material) {
        if (material == Material.POTION) {
            return "Fire Resistance Potion";
        }

        StringJoiner joiner = new StringJoiner(" ");
        for (String word : material.name().toLowerCase(Locale.ROOT).split("_")) {
            if (!word.isEmpty()) {
                joiner.add(Character.toUpperCase(word.charAt(0)) + word.substring(1));
            }
        }
        return joiner.toString();
    }
                           }
