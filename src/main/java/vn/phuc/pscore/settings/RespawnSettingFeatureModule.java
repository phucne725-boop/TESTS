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

/**
 * Adds one personal respawn choice to the existing /setting menu.
 * There is no separate per-player RTP toggle.
 */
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
                "Personal Spawn respawn setting enabled."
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
                            : "§eHồi sinh tại Spawn: TẮT"
            );

            meta.setLore(List.of(
                    "§7BẬT: Khi chết, bạn hồi sinh tại Spawn.",
                    "§7TẮT: Dùng Death RTP nếu server đang bật.",
                    "§7Nếu Death RTP server tắt, Minecraft tự xử lý.",
                    "§8Đây là lựa chọn hồi sinh duy nhất của bạn.",
                    "§eNhấn để đổi trạng thái."
            ));

            item.setItemMeta(meta);
        }

        event.getInventory().setItem(
                MENU_SLOT,
                item
        );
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
                        : "§eKhi chết, dùng Death RTP nếu server bật; "
                                + "nếu không sẽ hồi sinh bình thường."
        );

        plugin.getSoundService().play(
                player,
                enabled
                        ? SoundCue.SUCCESS
                        : SoundCue.GUI_CLICK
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
