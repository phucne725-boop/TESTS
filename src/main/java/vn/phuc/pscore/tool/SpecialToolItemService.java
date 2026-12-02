package vn.phuc.pscore.tool;

import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

public final class SpecialToolItemService {

    private final SpecialToolKeys keys;

    public SpecialToolItemService(SpecialToolKeys keys) {
        this.keys = keys;
    }

    public SpecialToolType getType(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return null;
        }

        PersistentDataContainer data =
                item.getItemMeta().getPersistentDataContainer();

        String id = data.get(
                keys.toolType(),
                PersistentDataType.STRING
        );

        return SpecialToolType.fromId(id);
    }

    public boolean isSpecialTool(ItemStack item) {
        return getType(item) != null;
    }

    public long getExpiry(ItemStack item) {
        if (item == null || !item.hasItemMeta()) {
            return 0L;
        }

        return item.getItemMeta()
                .getPersistentDataContainer()
                .getOrDefault(
                        keys.expiresAt(),
                        PersistentDataType.LONG,
                        0L
                );
    }

    public boolean isExpired(ItemStack item) {
        long expiry = getExpiry(item);

        return isSpecialTool(item)
                && expiry > 0L
                && System.currentTimeMillis() >= expiry;
    }

    public boolean removeExpired(ItemStack item) {
        if (!isExpired(item)) {
            return false;
        }

        item.setAmount(0);
        return true;
    }

    public boolean hasValidToolId(ItemStack item) {
        if (item == null || !item.hasItemMeta()) {
            return false;
        }

        String id = item.getItemMeta()
                .getPersistentDataContainer()
                .get(keys.toolId(), PersistentDataType.STRING);

        return id != null && !id.isBlank();
    }
}
