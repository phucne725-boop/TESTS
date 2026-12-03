package vn.phuc.pscore.tool;

import org.bukkit.block.BlockState;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.Objects;

public final class SpecialToolExpiryListener implements Listener {

    private final SpecialToolItemService items;
    private final SpecialToolExpiryService expiry;

    public SpecialToolExpiryListener(
            SpecialToolItemService items,
            SpecialToolExpiryService expiry
    ) {
        this.items = Objects.requireNonNull(items);
        this.expiry = Objects.requireNonNull(expiry);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        expiry.cleanPlayer(event.getPlayer());
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        ItemStack item = event.getItem();

        if (!items.isExpired(item)) {
            return;
        }

        event.setCancelled(true);

        Player player = event.getPlayer();

        if (event.getHand() == EquipmentSlot.OFF_HAND) {
            player.getInventory().setItemInOffHand(null);
        } else {
            player.getInventory().setItemInMainHand(null);
        }

        player.sendMessage(
                "§cCông cụ đặc biệt này đã hết hạn."
        );
    }

    @EventHandler
    public void onBlockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();

        ItemStack item = player.getInventory()
                .getItemInMainHand();

        if (!items.isExpired(item)) {
            return;
        }

        event.setCancelled(true);
        player.getInventory().setItemInMainHand(null);

        player.sendMessage(
                "§cCông cụ đặc biệt này đã hết hạn."
        );
    }

    @EventHandler
    public void onInventoryOpen(InventoryOpenEvent event) {
        if (event.getPlayer() instanceof Player player) {
            expiry.cleanPlayer(player);
        }

        Inventory inventory = event.getInventory();

        expiry.cleanInventory(inventory);

        if (inventory.getLocation() != null) {
            BlockState state = inventory.getLocation()
                    .getBlock()
                    .getState();

            expiry.cleanContainer(state);
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        ItemStack current = event.getCurrentItem();
        ItemStack cursor = event.getCursor();

        if (items.isExpired(current)) {
            event.setCurrentItem(null);
            event.setCancelled(true);

            event.getWhoClicked().sendMessage(
                    "§cVật phẩm đặc biệt đã hết hạn."
            );
        }

        if (items.isExpired(cursor)) {
            event.setCursor(null);
            event.setCancelled(true);

            event.getWhoClicked().sendMessage(
                    "§cVật phẩm đặc biệt đã hết hạn."
            );
        }
    }
}
