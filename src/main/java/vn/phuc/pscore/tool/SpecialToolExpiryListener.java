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
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

public final class SpecialToolExpiryListener implements Listener {

    private final SpecialToolItemService items;
    private final SpecialToolExpiryService expiry;

    public SpecialToolExpiryListener(
            SpecialToolItemService items,
            SpecialToolExpiryService expiry
    ) {
        this.items = items;
        this.expiry = expiry;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        expiry.cleanPlayer(event.getPlayer());
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        ItemStack item = event.getItem();

        if (items.removeExpired(item)) {
            player.getInventory().setItemInMainHand(null);
            player.sendMessage("§cCông cụ đặc biệt này đã hết hạn.");
        }
    }

    @EventHandler
    public void onBlockBreak(BlockBreakEvent event) {
        ItemStack item = event.getPlayer()
                .getInventory()
                .getItemInMainHand();

        if (items.removeExpired(item)) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(
                    "§cCông cụ đặc biệt này đã hết hạn."
            );
        }
    }

    @EventHandler
    public void onInventoryOpen(InventoryOpenEvent event) {
        if (event.getPlayer() instanceof Player player) {
            expiry.cleanPlayer(player);
        }

        Inventory inventory = event.getInventory();

        BlockState state =
                event.getView().getTopInventory().getLocation() == null
                        ? null
                        : event.getView().getTopInventory()
                                .getLocation()
                                .getBlock()
                                .getState();

        if (state != null) {
            expiry.cleanContainer(state);
        }

        expiry.cleanInventory(inventory);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        ItemStack current = event.getCurrentItem();
        ItemStack cursor = event.getCursor();

        if (items.removeExpired(current)) {
            event.setCurrentItem(null);
            event.getWhoClicked().sendMessage(
                    "§cVật phẩm đặc biệt đã hết hạn."
            );
        }

        if (items.removeExpired(cursor)) {
            event.setCursor(null);
            event.getWhoClicked().sendMessage(
                    "§cVật phẩm đặc biệt đã hết hạn."
            );
        }
    }
}
