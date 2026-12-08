package vn.phuc.pscore.tool;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.BlockState;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryPickupItemEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import vn.phuc.pscore.PSCore;

import java.util.Objects;

public final class SpecialToolExpiryListener implements Listener {

    private final PSCore plugin;
    private final SpecialToolItemService items;
    private final SpecialToolExpiryService expiry;

    public SpecialToolExpiryListener(
            PSCore plugin,
            SpecialToolItemService items,
            SpecialToolExpiryService expiry
    ) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.items = Objects.requireNonNull(items, "items");
        this.expiry = Objects.requireNonNull(expiry, "expiry");
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        expiry.cleanPlayer(event.getPlayer());
    }

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent event) {
        expiry.cleanChunk(event.getChunk());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        ItemStack item = event.getItem();
        if (!items.isExpired(item)) {
            return;
        }
        event.setCancelled(true);
        removeFromHand(event.getPlayer(), event.getHand());
        expiredMessage(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        if (!items.isExpired(player.getInventory().getItemInMainHand())) {
            return;
        }
        event.setCancelled(true);
        player.getInventory().setItemInMainHand(new ItemStack(Material.AIR));
        expiredMessage(player);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (!items.isExpired(event.getItemInHand())) {
            return;
        }
        event.setCancelled(true);
        removeFromHand(event.getPlayer(), EquipmentSlot.HAND);
        expiredMessage(event.getPlayer());
    }

    @EventHandler
    public void onInventoryOpen(InventoryOpenEvent event) {
        if (event.getPlayer() instanceof Player player) {
            expiry.cleanPlayer(player);
        }
        Inventory inventory = event.getInventory();
        expiry.cleanInventory(inventory);
        if (inventory.getLocation() != null) {
            BlockState state = inventory.getLocation().getBlock().getState();
            expiry.cleanContainer(state);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        boolean expired = items.isExpired(event.getCurrentItem())
                || items.isExpired(event.getCursor());
        int hotbarButton = event.getHotbarButton();
        if (hotbarButton >= 0 && event.getWhoClicked() instanceof Player player) {
            expired |= items.isExpired(player.getInventory().getItem(hotbarButton));
        }
        if (!expired) {
            return;
        }

        // Cancel first, then clean on the next tick so Bukkit cannot restore
        // the expired cursor/slot from the cancelled inventory transaction.
        event.setCancelled(true);
        event.getWhoClicked().sendMessage("§cVật phẩm đặc biệt đã hết hạn và bị xóa.");
        scheduleInventoryCleanup(
                event.getWhoClicked() instanceof Player player ? player : null,
                event.getView().getTopInventory(),
                event.getView().getBottomInventory()
        );
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!items.isExpired(event.getOldCursor())) {
            return;
        }
        event.setCancelled(true);
        event.getWhoClicked().sendMessage("§cCông cụ đặc biệt đã hết hạn và bị xóa.");
        scheduleInventoryCleanup(
                event.getWhoClicked() instanceof Player player ? player : null,
                event.getView().getTopInventory(),
                event.getView().getBottomInventory()
        );
    }

    private void scheduleInventoryCleanup(
            Player player,
            Inventory top,
            Inventory bottom
    ) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player != null && player.isOnline()) {
                expiry.cleanPlayer(player);
            }
            expiry.cleanInventory(top);
            if (bottom != top) {
                expiry.cleanInventory(bottom);
            }
        });
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryMove(InventoryMoveItemEvent event) {
        if (!items.isExpired(event.getItem())) {
            return;
        }
        event.setCancelled(true);
        Inventory source = event.getSource();
        Bukkit.getScheduler().runTask(
                plugin,
                () -> expiry.cleanInventory(source)
        );
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryPickup(InventoryPickupItemEvent event) {
        Item itemEntity = event.getItem();
        if (!items.isExpired(itemEntity.getItemStack())) {
            return;
        }
        event.setCancelled(true);
        itemEntity.remove();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityPickup(EntityPickupItemEvent event) {
        if (!items.isExpired(event.getItem().getItemStack())) {
            return;
        }
        event.setCancelled(true);
        event.getItem().remove();
        if (event.getEntity() instanceof Player player) {
            expiredMessage(player);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        if (!items.isExpired(event.getItemDrop().getItemStack())) {
            return;
        }
        event.setCancelled(true);
        Bukkit.getScheduler().runTask(
                plugin,
                () -> expiry.cleanPlayer(event.getPlayer())
        );
        expiredMessage(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onHeld(PlayerItemHeldEvent event) {
        PlayerInventory inventory = event.getPlayer().getInventory();
        if (!items.isExpired(inventory.getItem(event.getNewSlot()))) {
            return;
        }
        event.setCancelled(true);
        Bukkit.getScheduler().runTask(
                plugin,
                () -> expiry.cleanPlayer(event.getPlayer())
        );
        expiredMessage(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSwapHands(PlayerSwapHandItemsEvent event) {
        boolean expired = false;
        if (items.isExpired(event.getMainHandItem())) {
            event.getPlayer().getInventory().setItemInMainHand(new ItemStack(Material.AIR));
            expired = true;
        }
        if (items.isExpired(event.getOffHandItem())) {
            event.getPlayer().getInventory().setItemInOffHand(new ItemStack(Material.AIR));
            expired = true;
        }
        if (expired) {
            event.setCancelled(true);
            Bukkit.getScheduler().runTask(
                    plugin,
                    () -> expiry.cleanPlayer(event.getPlayer())
            );
            expiredMessage(event.getPlayer());
        }
    }

    private void removeFromHand(Player player, EquipmentSlot hand) {
        if (hand == EquipmentSlot.OFF_HAND) {
            player.getInventory().setItemInOffHand(new ItemStack(Material.AIR));
        } else {
            player.getInventory().setItemInMainHand(new ItemStack(Material.AIR));
        }
    }

    private void expiredMessage(Player player) {
        player.sendMessage("§cCông cụ đặc biệt này đã hết hạn và bị xóa.");
    }
            }
