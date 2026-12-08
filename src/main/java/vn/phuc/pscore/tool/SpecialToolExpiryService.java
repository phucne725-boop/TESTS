package vn.phuc.pscore.tool;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.World;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

public final class SpecialToolExpiryService {

    private final SpecialToolItemService items;

    public SpecialToolExpiryService(SpecialToolItemService items) {
        this.items = items;
    }

    public int cleanInventory(Inventory inventory) {
        if (inventory == null) {
            return 0;
        }

        int removed = 0;
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            ItemStack item = inventory.getItem(slot);
            if (items.isExpired(item)) {
                inventory.setItem(slot, null);
                removed++;
            } else if (items.updateRemainingLore(item)) {
                inventory.setItem(slot, item);
            }
        }
        return removed;
    }

    public int cleanPlayer(Player player) {
        if (player == null) {
            return 0;
        }
        PlayerInventory inventory = player.getInventory();
        int removed = cleanInventory(inventory);
        removed += cleanInventory(player.getEnderChest());

        ItemStack[] armor = inventory.getArmorContents();
        removed += cleanItemArray(armor);
        inventory.setArmorContents(armor);

        ItemStack[] extra = inventory.getExtraContents();
        removed += cleanItemArray(extra);
        inventory.setExtraContents(extra);

        ItemStack cursor = player.getItemOnCursor();
        if (items.isExpired(cursor)) {
            player.setItemOnCursor(null);
            removed++;
        } else if (items.updateRemainingLore(cursor)) {
            player.setItemOnCursor(cursor);
        }
        return removed;
    }


    private int cleanItemArray(ItemStack[] contents) {
        if (contents == null) {
            return 0;
        }
        int removed = 0;
        for (int slot = 0; slot < contents.length; slot++) {
            ItemStack item = contents[slot];
            if (items.isExpired(item)) {
                contents[slot] = null;
                removed++;
            } else if (items.updateRemainingLore(item)) {
                contents[slot] = item;
            }
        }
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

    public int cleanChunk(Chunk chunk) {
        if (chunk == null) {
            return 0;
        }
        int removed = 0;
        for (BlockState state : chunk.getTileEntities()) {
            if (state instanceof Container container) {
                removed += cleanInventory(container.getInventory());
            }
        }
        return removed;
    }

    /** Only scans chunks that are already loaded; it never force-loads a chunk. */
    public int cleanLoadedContainers() {
        int removed = 0;
        for (World world : Bukkit.getWorlds()) {
            for (Chunk chunk : world.getLoadedChunks()) {
                removed += cleanChunk(chunk);
            }
        }
        return removed;
    }

    public int cleanExpiredItemEntities() {
        int removed = 0;
        for (World world : Bukkit.getWorlds()) {
            for (Item itemEntity : world.getEntitiesByClass(Item.class)) {
                if (items.isExpired(itemEntity.getItemStack())) {
                    itemEntity.remove();
                    removed++;
                } else if (items.updateRemainingLore(itemEntity.getItemStack())) {
                    itemEntity.setItemStack(itemEntity.getItemStack());
                }
            }
        }
        return removed;
    }
}
