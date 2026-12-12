package vn.phuc.pscore.shop;

import org.bukkit.Material;

/** Các danh mục hiển thị trong Shop PS-SMP. */
public enum ShopCategory {

    PVP_CRYSTAL("PvP Crystal", Material.END_CRYSTAL),
    NETHER("Nether", Material.NETHERRACK),
    COMING_SOON("Sắp có", Material.BARRIER),
    FOOD("Food", Material.COOKED_COD),
    END("The End", Material.END_STONE);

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
