package vn.phuc.pscore.tool;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

public final class SpecialToolExpiryService {

    private final SpecialToolItemService items;

    public SpecialToolExpiryService(SpecialToolItemService items) {
        this.items = items;
    }

    public int cleanInventory(Inventory inventory) {
        int removed = 0;

        for (int slot = 0; slot < inventory.getSize(); slot++) {
            ItemStack item = inventory.getItem(slot);

            if (items.removeExpired(item)) {
                inventory.setItem(slot, null);
                removed++;
            }
        }

        return removed;
    }

    public int cleanPlayer(Player player) {
        int removed = cleanInventory(player.getInventory());
        removed += cleanInventory(player.getEnderChest());
        return removed;
    }

    public int cleanOnlinePlayers() {
        int removed = 0;

        for (Player player : Bukkit.getOnlinePlayers()) {
            removed += cleanPlayer(player);
        }

        return removed;
    }

    public int cleanContainer(BlockState state) {
        if (!(state instanceof Container container)) {
            return 0;
        }

        return cleanInventory(container.getInventory());
    }

    public int cleanLoadedContainers() {
        int removed = 0;

        for (World world : Bukkit.getWorlds()) {
            for (var chunk : world.getLoadedChunks()) {
                for (BlockState state : chunk.getTileEntities()) {
                    if (state instanceof Container container) {
                        removed += cleanInventory(container.getInventory());
                    }
                }
            }
        }

        return removed;
    }
}
