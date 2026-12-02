package vn.phuc.pscore.tool;

import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

public final class SpecialToolInventoryService {

    private final SpecialToolItemService items;

    public SpecialToolInventoryService(SpecialToolItemService items) {
        this.items = items;
    }

    public int removeExpired(Inventory inventory) {
        int removed = 0;

        for (int slot = 0; slot < inventory.getSize(); slot++) {
            ItemStack item = inventory.getItem(slot);

            if (items.isExpired(item)) {
                inventory.setItem(slot, null);
                removed++;
            }
        }

        return removed;
    }

    public int removeExpired(Player player) {
        int removed = 0;

        removed += removeExpired(player.getInventory());
        removed += removeExpired(player.getEnderChest());

        return removed;
    }

    public boolean canUse(Player player, ItemStack item) {
        if (!items.isSpecialTool(item)) {
            return true;
        }

        if (!items.isExpired(item)) {
            return true;
        }

        removeExpired(player);
        player.sendMessage("§cCông cụ đặc biệt này đã hết hạn.");
        return false;
    }
}
