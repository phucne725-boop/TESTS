package vn.phuc.pscore.shop;

import org.bukkit.Material;

/** Danh mục hiển thị trong Shop PS-SMP, theo đúng thứ tự menu. */
public enum ShopCategory {

    MACE_SWORD_PVP("Mace-Sword PvP", Material.MACE),
    NETHER("Nether", Material.NETHERRACK),
    END("The End", Material.END_STONE),
    FOOD("Food", Material.COOKED_COD),
    COMING_SOON("Sắp có", Material.BARRIER);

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
