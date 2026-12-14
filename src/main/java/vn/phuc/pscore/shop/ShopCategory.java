package vn.phuc.pscore.shop;

import org.bukkit.Material;

/** Các danh mục hiển thị trong Shop PS-SMP. */
public enum ShopCategory {

    MACE_SWORD_PVP("Mace-Sword PvP", Material.MACE),
    NETHER("Nether", Material.NETHERRACK),
    FOOD("Food", Material.COOKED_COD),
    END("The End", Material.END_STONE),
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
