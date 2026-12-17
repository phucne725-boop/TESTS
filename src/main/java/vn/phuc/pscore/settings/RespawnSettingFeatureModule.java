package vn.phuc.pscore.settings;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.sound.SoundCue;

import java.util.List;
import java.util.Objects;

/** Adds the personal respawn choice to the existing /setting menu without rewriting its controller. */
public final class RespawnSettingFeatureModule
        implements PSCore.FeatureModule, Listener {

    private static final int MENU_SLOT = 26;

    private PSCore plugin;
    private RespawnPreferenceService preferenceService;

    @Override
    public void enable(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");

        preferenceService = new RespawnPreferenceService(
                new RespawnPreferenceRepository(
                        plugin.getDatabaseManager()
                )
        );

        Bukkit.getPluginManager().registerEvents(
                this,
                plugin
        );

        plugin.getLogger().info(
                "Personal Spawn/RTP respawn setting enabled."
        );
    }

    public RespawnPreferenceService getPreferenceService() {
        if (preferenceService == null) {
            throw new IllegalStateException(
                    "Respawn setting module is not enabled."
            );
        }

        return preferenceService;
    }

    @EventHandler(
            priority = EventPriority.HIGHEST,
            ignoreCancelled = true
    )
    public void onSettingsOpen(InventoryOpenEvent event) {
        if (!(event.getPlayer() instanceof Player player)
                || !(event.getInventory().getHolder()
                instanceof SettingsMenuHolder holder)
                || holder.screen() != SettingsMenuHolder.Screen.MAIN
                || !holder.playerId().equals(player.getUniqueId())) {
            return;
        }

        boolean spawn = preferenceService.isSpawnEnabled(
                player.getUniqueId()
        );

        ItemStack item = new ItemStack(
                spawn
                        ? Material.RESPAWN_ANCHOR
                        : Material.ENDER_PEARL
        );

        ItemMeta meta = item.getItemMeta();

        if (meta != null) {
            meta.setDisplayName(
                    spawn
                            ? "§aHồi sinh tại Spawn: BẬT"
                            : "§eHồi sinh bằng RTP: BẬT"
            );

            meta.setLore(List.of(
                    "§7BẬT: Khi chết, bạn hồi sinh tại Spawn.",
                    "§7TẮT: Khi chết, hệ thống dùng Death RTP.",
                    "§8Cài đặt này chỉ áp dụng cho tài khoản của bạn.",
                    "§eNhấn để đổi trạng thái."
            ));

            item.setItemMeta(meta);
        }

        event.getInventory().setItem(MENU_SLOT, item);
    }

    @EventHandler(
            priority = EventPriority.HIGH,
            ignoreCancelled = false
    )
    public void onSettingsClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder()
                instanceof SettingsMenuHolder holder)
                || holder.screen() != SettingsMenuHolder.Screen.MAIN
                || event.getRawSlot() != MENU_SLOT
                || !(event.getWhoClicked() instanceof Player player)
                || event.getClickedInventory()
                != event.getView().getTopInventory()
                || !holder.playerId().equals(player.getUniqueId())) {
            return;
        }

        event.setCancelled(true);

        boolean enabled = preferenceService.toggle(
                player.getUniqueId()
        );

        player.sendMessage(
                enabled
                        ? "§aKhi chết, bạn sẽ hồi sinh tại Spawn."
                        : "§eKhi chết, bạn sẽ sử dụng Death RTP."
        );

        plugin.getSoundService().play(
                player,
                enabled ? SoundCue.SUCCESS : SoundCue.GUI_CLICK
        );

        SettingsMenuController settings =
                plugin.getFeature(SettingsMenuController.class);

        if (settings != null) {
            settings.openMain(player);
        }
    }

    @Override
    public void disable() {
        preferenceService = null;
        plugin = null;
    }
            }
