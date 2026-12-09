package vn.phuc.pscore.tool;

import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

/** Small PDC-only expiry check usable by AH code without depending on the tool module. */
public final class SpecialToolExpiryGuard {

    private static final NamespacedKey TYPE_KEY = key("pscore:special_tool_type");
    private static final NamespacedKey EXPIRY_KEY = key("pscore:special_tool_expires_at");

    private SpecialToolExpiryGuard() {
    }

    private static NamespacedKey key(String value) {
        NamespacedKey key = NamespacedKey.fromString(value);
        if (key == null) {
            throw new ExceptionInInitializerError("Invalid special-tool key: " + value);
        }
        return key;
    }

    public static boolean isSpecialTool(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return false;
        }
        String type = item.getItemMeta().getPersistentDataContainer()
                .get(TYPE_KEY, PersistentDataType.STRING);
        return type != null && !type.isBlank();
    }

    public static boolean isExpired(ItemStack item) {
        if (!isSpecialTool(item)) {
            return false;
        }
        Long expiresAt = item.getItemMeta().getPersistentDataContainer()
                .get(EXPIRY_KEY, PersistentDataType.LONG);
        return expiresAt == null
                || expiresAt <= 0L
                || System.currentTimeMillis() >= expiresAt;
    }
}
