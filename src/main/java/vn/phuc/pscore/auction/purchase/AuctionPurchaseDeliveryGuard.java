package vn.phuc.pscore.auction.purchase;

import org.bukkit.NamespacedKey;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.ItemDespawnEvent;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Prevents a transaction-tagged delivery from being moved or used while its
 * purchase journal is unresolved. This keeps rollback inventory evidence intact.
 */
public final class AuctionPurchaseDeliveryGuard implements Listener {

    private final AuctionPurchaseHistoryRepository history;
    private final NamespacedKey deliveryKey;

    public AuctionPurchaseDeliveryGuard(
            Plugin plugin,
            AuctionPurchaseHistoryRepository history
    ) {
        Objects.requireNonNull(plugin, "plugin");
        this.history = Objects.requireNonNull(history, "history");
        this.deliveryKey = new NamespacedKey(
                plugin,
                "auction_purchase_delivery"
        );
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }

        boolean protectedItem = isTagged(event.getCurrentItem())
                || isTagged(event.getCursor());

        if (event.getClick().name().equals("NUMBER_KEY")) {
            int hotbar = event.getHotbarButton();
            if (hotbar >= 0 && hotbar < 9) {
                protectedItem |= isTagged(player.getInventory().getItem(hotbar));
            }
        }

        if (event.getClick().name().equals("SWAP_OFFHAND")) {
            protectedItem |= isTagged(player.getInventory().getItemInOffHand())
                    || isTagged(player.getInventory().getItemInMainHand());
        }

        if (event.getAction() == InventoryAction.COLLECT_TO_CURSOR
                && containsTaggedItem(player)) {
            protectedItem = true;
        }

        if (protectedItem) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (isTagged(event.getOldCursor())
                || event.getNewItems().values().stream().anyMatch(this::isTagged)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        if (isTagged(event.getItemDrop().getItemStack())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSwapHands(PlayerSwapHandItemsEvent event) {
        if (isTagged(event.getMainHandItem())
                || isTagged(event.getOffHandItem())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        if (isTagged(event.getItem())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        Player player = event.getPlayer();
        if (isTagged(player.getInventory().getItemInMainHand())
                || isTagged(player.getInventory().getItemInOffHand())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onConsume(PlayerItemConsumeEvent event) {
        if (isTagged(event.getItem())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (isTagged(event.getItemInHand())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryMove(InventoryMoveItemEvent event) {
        if (isTagged(event.getItem())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityPickup(EntityPickupItemEvent event) {
        Item dropped = event.getItem();
        UUID transactionId = getTransactionId(dropped.getItemStack()).orElse(null);
        if (transactionId == null) {
            return;
        }

        Optional<AuctionPurchaseRecord> record;
        try {
            record = history.findByRequestId(transactionId);
        } catch (RuntimeException exception) {
            event.setCancelled(true);
            return;
        }

        if (record.isEmpty()) {
            event.setCancelled(true);
            return;
        }

        if (record.get().status() == AuctionPurchaseStatus.SUCCESS) {
            dropped.setItemStack(removeToken(dropped.getItemStack()));
            return;
        }

        Entity picker = event.getEntity();
        if (!(picker instanceof Player player)
                || !record.get().buyerId().equals(player.getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onItemDespawn(ItemDespawnEvent event) {
        if (isTagged(event.getEntity().getItemStack())) {
            event.setCancelled(true);
        }
    }

    private boolean containsTaggedItem(Player player) {
        for (ItemStack item : player.getInventory().getContents()) {
            if (isTagged(item)) {
                return true;
            }
        }
        return false;
    }

    private boolean isTagged(ItemStack item) {
        UUID transactionId = getTransactionId(item).orElse(null);
        if (transactionId == null) {
            return false;
        }

        try {
            Optional<AuctionPurchaseRecord> record =
                    history.findByRequestId(transactionId);
            /*
             * A successful purchase owns the item permanently. If token
             * cleanup could not be persisted during completion, do not leave
             * the buyer with a frozen item. Unresolved or missing records stay
             * protected because their delivery outcome is not proven.
             */
            return record.isEmpty()
                    || record.get().status() != AuctionPurchaseStatus.SUCCESS;
        } catch (RuntimeException exception) {
            // Fail closed: a database read error must not release an uncertain item.
            return true;
        }
    }

    private Optional<UUID> getTransactionId(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return Optional.empty();
        }

        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return Optional.empty();
        }

        String raw = meta.getPersistentDataContainer().get(
                deliveryKey,
                PersistentDataType.STRING
        );
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }

        try {
            return Optional.of(UUID.fromString(raw));
        } catch (IllegalArgumentException exception) {
            return Optional.empty();
        }
    }

    private ItemStack removeToken(ItemStack source) {
        ItemStack cleaned = source.clone();
        ItemMeta meta = cleaned.getItemMeta();
        if (meta == null) {
            return cleaned;
        }

        meta.getPersistentDataContainer().remove(deliveryKey);
        cleaned.setItemMeta(meta);
        return cleaned;
    }
          }
