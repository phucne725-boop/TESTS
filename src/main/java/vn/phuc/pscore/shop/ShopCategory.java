package vn.phuc.pscore.shop;

import org.bukkit.Material;

/** The five visible categories in the PS-SMP main shop. */
public enum ShopCategory {

    PVP_CRYSTAL("PvP Crystal", Material.END_CRYSTAL),
    END("The End", Material.END_STONE),
    NETHER("Nether", Material.NETHERRACK),
    FOOD("Food", Material.COOKED_COD),
    QUICK_BUY("Quick Buy", Material.EMERALD);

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
