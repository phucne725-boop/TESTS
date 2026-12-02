package vn.phuc.pscore.tool;

import org.bukkit.Material;

public enum SpecialToolType {

    SILK_TOUCH_PICKAXE(
            "silk_touch_pickaxe",
            "Cuốc 3x3 Silk Touch",
            Material.DIAMOND_PICKAXE,
            10_000_000L
    ),

    FORTUNE_PICKAXE(
            "fortune_pickaxe",
            "Cuốc 3x3 Fortune III",
            Material.DIAMOND_PICKAXE,
            10_000_000L
    ),

    TREE_AXE(
            "tree_axe",
            "Rìu chặt cây",
            Material.DIAMOND_AXE,
            10_000_000L
    ),

    CHEST_SELL_AXE(
            "chest_sell_axe",
            "Rìu bán đồ trong rương",
            Material.DIAMOND_AXE,
            10_000_000L
    );

    private final String id;
    private final String displayName;
    private final Material material;
    private final long price;

    SpecialToolType(
            String id,
            String displayName,
            Material material,
            long price
    ) {
        this.id = id;
        this.displayName = displayName;
        this.material = material;
        this.price = price;
    }

    public String getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }

    public Material getMaterial() {
        return material;
    }

    public long getPrice() {
        return price;
    }

    public static SpecialToolType fromId(String id) {
        if (id == null) {
            return null;
        }

        for (SpecialToolType type : values()) {
            if (type.id.equalsIgnoreCase(id)) {
                return type;
            }
        }

        return null;
    }
}
