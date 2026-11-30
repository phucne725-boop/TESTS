package vn.phuc.pscore.shop;

import org.bukkit.Material;

public enum ShopCategory {

    GEAR("Trang bị", Material.DIAMOND_CHESTPLATE),
    END("The End", Material.END_STONE),
    NETHER("Nether", Material.NETHERRACK),
    FOOD("Thức ăn", Material.COOKED_BEEF),
    TOOL("Công cụ", Material.DIAMOND_PICKAXE);

    private final String displayName;
    private final Material icon;

    ShopCategory(String displayName, Material icon) {
        this.displayName = displayName;
        this.icon = icon;
    }

    public String getDisplayName() {
        return displayName;
    }

    public Material getIcon() {
        return icon;
    }
}
