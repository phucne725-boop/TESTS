package vn.phuc.pscore.auction.purchase;

import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.auth.AuthFormCompletedEvent;
import vn.phuc.pscore.auth.AuthFormType;

import java.util.Objects;

/**
 * Protects items while an AH purchase is not yet durably completed and
 * retries unfinished purchase checkpoints after successful authentication.
 */
public final class AuctionPurchaseRecoveryListener implements Listener {

    private final PSCore plugin;
    private final AuctionPurchaseService purchaseService;
    private final NamespacedKey deliveryKey;

    public AuctionPurchaseRecoveryListener(
            PSCore plugin,
            AuctionPurchaseService purchaseService
    ) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.purchaseService = Objects.requireNonNull(
                purchaseService,
                "purchaseService"
        );
        this.deliveryKey = new NamespacedKey(
                plugin,
                "auction_purchase_delivery"
        );
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onAuthenticated(AuthFormCompletedEvent event) {
        if (!event.isSuccessful()
                || event.getFormType() == AuthFormType.CHANGE_PASSWORD) {
            return;
        }

        Player player = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                recoverPurchases(player);
            }
        }, 2L);
    }

    /**
     * While a delivery marker is present, block inventory operations for
     * that player. This prevents the transaction item being moved to a chest,
     * another player, cursor, or another slot before the purchase is settled.
     */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }

        boolean marked = hasDeliveryToken(player)
                || hasDeliveryToken(event.getCurrentItem())
                || hasDeliveryToken(event.getCursor());

        int hotbarButton = event.getHotbarButton();
        if (hotbarButton >= 0) {
            marked |= hasDeliveryToken(
                    player.getInventory().getItem(hotbarButton)
            );
        }

        if (marked) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }

        if (hasDeliveryToken(player)
                || hasDeliveryToken(event.getOldCursor())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryMove(InventoryMoveItemEvent event) {
        if (hasDeliveryToken(event.getItem())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrop(PlayerDropItemEvent event) {
        if (hasDeliveryToken(event.getPlayer())
                || hasDeliveryToken(event.getItemDrop().getItemStack())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSwap(PlayerSwapHandItemsEvent event) {
        if (hasDeliveryToken(event.getPlayer())
                || hasDeliveryToken(event.getMainHandItem())
                || hasDeliveryToken(event.getOffHandItem())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteract(PlayerInteractEvent event) {
        if (hasDeliveryToken(event.getItem())
                || hasDeliveryToken(
                        event.getPlayer().getInventory().getItemInOffHand()
                )) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        Player player = event.getPlayer();
        PlayerInventory inventory = player.getInventory();
        if (hasDeliveryToken(inventory.getItemInMainHand())
                || hasDeliveryToken(inventory.getItemInOffHand())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onConsume(PlayerItemConsumeEvent event) {
        if (hasDeliveryToken(event.getItem())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onItemDamage(PlayerItemDamageEvent event) {
        if (hasDeliveryToken(event.getItem())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBlockBreak(BlockBreakEvent event) {
        PlayerInventory inventory = event.getPlayer().getInventory();
        if (hasDeliveryToken(inventory.getItemInMainHand())
                || hasDeliveryToken(inventory.getItemInOffHand())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (hasDeliveryToken(event.getItemInHand())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onShootBow(EntityShootBowEvent event) {
        if (event.getEntity() instanceof Player
                && hasDeliveryToken(event.getBow())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onAttack(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player player)) {
            return;
        }

        PlayerInventory inventory = player.getInventory();
        if (hasDeliveryToken(inventory.getItemInMainHand())
                || hasDeliveryToken(inventory.getItemInOffHand())) {
            event.setCancelled(true);
        }
    }

    private void recoverPurchases(Player player) {
        try {
            AuctionPurchaseService.RecoverySummary summary =
                    purchaseService.recoverFor(player.getUniqueId());

            if (summary.completed() > 0) {
                player.sendMessage(
                        "§aĐã khôi phục " + summary.completed()
                                + " giao dịch AH thành công."
                );
            }
            if (summary.refunded() > 0) {
                player.sendMessage(
                        "§eĐã hoàn tiền " + summary.refunded()
                                + " giao dịch AH bị gián đoạn."
                );
            }
            if (summary.failed() > 0) {
                player.sendMessage(
                        "§cCó " + summary.failed()
                                + " giao dịch AH không thể hoàn tất."
                );
            }
            if (summary.pending() > 0) {
                player.sendMessage(
                        "§eCòn " + summary.pending()
                                + " giao dịch AH đang chờ đối soát."
                );
            }
            if (summary.needsReview() > 0) {
                player.sendMessage(
                        "§cCó " + summary.needsReview()
                                + " giao dịch AH cần Admin/Helper kiểm tra."
                );
            }
        } catch (Exception exception) {
            plugin.getLogger().warning(
                    "Could not recover auction purchases for "
                            + player.getUniqueId() + ": "
                            + exception.getMessage()
            );
            player.sendMessage(
                    "§cKhông thể tự đối soát giao dịch AH lúc này. "
                            + "Vui lòng báo Admin/Helper."
            );
        }
    }

    private boolean hasDeliveryToken(Player player) {
        if (player == null) {
            return false;
        }

        PlayerInventory inventory = player.getInventory();
        return containsDeliveryToken(inventory.getStorageContents())
                || containsDeliveryToken(inventory.getArmorContents())
                || containsDeliveryToken(inventory.getExtraContents())
                || hasDeliveryToken(player.getItemOnCursor());
    }

    private boolean containsDeliveryToken(ItemStack[] contents) {
        for (ItemStack item : contents) {
            if (hasDeliveryToken(item)) {
                return true;
            }
        }
        return false;
    }

    private boolean hasDeliveryToken(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return false;
        }

        ItemMeta meta = item.getItemMeta();
        return meta != null
                && meta.getPersistentDataContainer().has(
                        deliveryKey,
                        PersistentDataType.STRING
                );
    }
    }
