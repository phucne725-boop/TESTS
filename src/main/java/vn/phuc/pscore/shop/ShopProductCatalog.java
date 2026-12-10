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

/** Creates Shop products from enabled entries in sell-prices.yml/database. */
public final class ShopProductCatalog {

    private static final List<Material> PVP_ORDER = List.of(
            Material.OBSIDIAN,
            Material.END_CRYSTAL,
            Material.RESPAWN_ANCHOR,
            Material.GLOWSTONE,
            Material.GOLDEN_APPLE,
            Material.ENDER_PEARL,
            Material.TOTEM_OF_UNDYING,
            Material.SHIELD,
            Material.CRYING_OBSIDIAN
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

    private static final List<Material> GEAR_ORDER = List.of(
            Material.TOTEM_OF_UNDYING,
            Material.SHIELD,
            Material.ELYTRA,
            Material.BOW,
            Material.CROSSBOW,
            Material.TRIDENT,
            Material.MACE,
            Material.NETHERITE_INGOT,
            Material.NETHERITE_SCRAP
    );

    // Food contains fish and light foods, not beef or chicken.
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

    private static final List<Material> QUICK_BUY_ORDER = List.of(
            Material.OBSIDIAN,
            Material.END_CRYSTAL,
            Material.GOLDEN_APPLE,
            Material.ENDER_PEARL,
            Material.TOTEM_OF_UNDYING,
            Material.SHIELD,
            Material.CRYING_OBSIDIAN,
            Material.RESPAWN_ANCHOR,
            Material.GLOWSTONE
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

        List<Material> order = switch (category) {
            case PVP_CRYSTAL -> PVP_ORDER;
            case NETHER -> NETHER_ORDER;
            case GEAR -> GEAR_ORDER;
            case FOOD -> FOOD_ORDER;
            case END -> END_ORDER;
            case QUICK_BUY -> QUICK_BUY_ORDER;
        };

        return productsInOrder(order, configured, category);
    }

    public List<ShopProduct> getAll() {
        List<ShopProduct> products = new ArrayList<>();

        for (ShopCategory category : ShopCategory.values()) {
            if (category != ShopCategory.QUICK_BUY) {
                products.addAll(get(category));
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
        List<ShopProduct> products = new ArrayList<>(order.size());

        for (Material material : order) {
            SellPriceEntry entry = configured.get(material);

            if (entry != null) {
                products.add(create(entry, category));
            }
        }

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

    private String niceName(Material material) {
        StringJoiner joiner = new StringJoiner(" ");

        for (String word : material.name()
                .toLowerCase(Locale.ROOT)
                .split("_")) {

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
