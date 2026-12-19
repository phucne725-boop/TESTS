package vn.phuc.pscore.settings;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.cluster.ClusterFeatureModule;
import vn.phuc.pscore.cluster.ClusterId;
import vn.phuc.pscore.sound.SoundCue;

import java.util.List;
import java.util.Objects;

/** Adds the Duel invite setting and maintains active cluster context for all settings modules. */
public final class DuelInviteSettingsFeatureModule
        implements PSCore.FeatureModule, Listener {

    private PSCore plugin;
    private DuelInvitePreferenceService preferences;

    @Override
    public void enable(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.preferences = new DuelInvitePreferenceService(
                plugin.getDatabaseManager()
        );
        DuelInvitePreferenceAccess.bind(preferences);
        Bukkit.getPluginManager().registerEvents(this, plugin);

        // Feature modules load before ClusterFeatureModule. The scheduled sync runs
        // after the full module list has initialized, if this is a plugin reload.
        Bukkit.getScheduler().runTask(plugin, () -> {
            for (Player player : Bukkit.getOnlinePlayers()) {
                syncClusterContext(player);
            }
        });
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSettingsMenuOpen(InventoryOpenEvent event) {
        if (!(event.getPlayer() instanceof Player player)) {
            return;
        }
        if (!(event.getView().getTopInventory().getHolder()
                instanceof SettingsMenuHolder holder)
                || holder.screen() != SettingsMenuHolder.Screen.MAIN
                || !holder.playerId().equals(player.getUniqueId())) {
            return;
        }
        updateToggleItem(event.getView().getTopInventory(), player);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSettingsMenuClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder()
                instanceof SettingsMenuHolder holder)
                || holder.screen() != SettingsMenuHolder.Screen.MAIN
                || event.getRawSlot() != 32) {
            return;
        }

        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)
                || !holder.playerId().equals(player.getUniqueId())) {
            return;
        }

        try {
            boolean enabled = preferences.toggle(player.getUniqueId());
            player.sendMessage(
                    enabled
                            ? "§aĐã bật nhận lời mời Duel trong cụm hiện tại."
                            : "§eĐã tắt nhận lời mời Duel trong cụm hiện tại."
            );
            plugin.getSoundService().play(player, SoundCue.GUI_CLICK);
            updateToggleItem(event.getView().getTopInventory(), player);
        } catch (RuntimeException exception) {
            plugin.getLogger().warning(
                    "Could not update Duel invitation preference for "
                            + player.getName() + ": " + exception.getMessage()
            );
            player.sendMessage("§cKhông thể lưu cài đặt Duel. Vui lòng thử lại.");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onTeleport(PlayerTeleportEvent event) {
        if (!event.isCancelled()) {
            syncClusterContext(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorldChange(PlayerChangedWorldEvent event) {
        syncClusterContext(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        syncClusterContext(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        ClusterContextAccess.clear(event.getPlayer().getUniqueId());
    }

    private void syncClusterContext(Player player) {
        if (plugin == null || player == null) {
            return;
        }
        ClusterFeatureModule clusters = plugin.getFeature(ClusterFeatureModule.class);
        if (clusters == null) {
            return;
        }
        ClusterId cluster = clusters.getCluster(player).orElse(null);
        if (cluster == null) {
            ClusterContextAccess.clear(player.getUniqueId());
        } else {
            ClusterContextAccess.set(player.getUniqueId(), cluster);
            CommunicationSettingsAccess.preload(player.getUniqueId());
        }
    }

    private void updateToggleItem(Inventory inventory, Player player) {
        boolean enabled = preferences.isEnabled(player.getUniqueId());
        ItemStack item = new ItemStack(Material.IRON_SWORD);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(
                    (enabled ? "§a" : "§c") + "Nhận lời mời Duel: "
                            + (enabled ? "BẬT" : "TẮT")
            );
            meta.setLore(List.of(
                    "§7Cho phép hoặc chặn người khác thách đấu bạn.",
                    "§7Cài đặt này được lưu riêng cho cụm hiện tại.",
                    "§eNhấn để đổi trạng thái."
            ));
            item.setItemMeta(meta);
        }
        inventory.setItem(32, item);
    }

    @Override
    public void disable() {
        if (preferences != null) {
            DuelInvitePreferenceAccess.unbind(preferences);
            preferences = null;
        }
        if (plugin != null) {
            for (Player player : Bukkit.getOnlinePlayers()) {
                ClusterContextAccess.clear(player.getUniqueId());
            }
        }
        plugin = null;
    }
}
