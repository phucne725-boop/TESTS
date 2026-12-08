package vn.phuc.pscore.settings;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.sound.SoundCue;

import java.util.List;
import java.util.Objects;

/** Adds two independent Pay controls to the existing /setting main screen. */
public final class PaySettingsFeatureModule
        implements PSCore.FeatureModule, Listener {

    private static final int SENDING_SLOT = 26;
    private static final int RECEIVING_SLOT = 27;

    private PSCore plugin;
    private PaySettingsRepository repository;

    @Override
    public void enable(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin);

        repository = new PaySettingsRepository(
                plugin.getDatabaseManager()
        );

        PaySettingsAccess.bind(repository);

        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryOpen(InventoryOpenEvent event) {
        Inventory top = event.getView().getTopInventory();

        if (!(top.getHolder() instanceof SettingsMenuHolder holder)
                || holder.screen() != SettingsMenuHolder.Screen.MAIN) {
            return;
        }

        PaySettingsRepository.PaySettings settings =
                repository.get(holder.playerId());

        top.setItem(
                SENDING_SLOT,
                createItem(
                        Material.GOLD_INGOT,
                        "Cho phép gửi Pay",
                        settings.allowSending(),
                        "§7Tắt: bạn không thể dùng /pay để gửi tiền."
                )
        );

        top.setItem(
                RECEIVING_SLOT,
                createItem(
                        Material.CHEST,
                        "Cho phép nhận Pay",
                        settings.allowReceiving(),
                        "§7Tắt: người khác không thể chuyển tiền cho bạn."
                )
        );
    }

    @EventHandler(
            priority = EventPriority.HIGH,
            ignoreCancelled = false
    )
    public void onInventoryClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();

        if (!(top.getHolder() instanceof SettingsMenuHolder holder)
                || holder.screen() != SettingsMenuHolder.Screen.MAIN
                || event.getClickedInventory() != top) {
            return;
        }

        int slot = event.getRawSlot();

        if (slot != SENDING_SLOT && slot != RECEIVING_SLOT) {
            return;
        }

        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)
                || !holder.playerId().equals(player.getUniqueId())) {
            return;
        }

        try {
            boolean enabled = slot == SENDING_SLOT
                    ? PaySettingsAccess.toggleSending(player.getUniqueId())
                    : PaySettingsAccess.toggleReceiving(player.getUniqueId());

            String option = slot == SENDING_SLOT
                    ? "gửi tiền"
                    : "nhận tiền";

            player.sendMessage(
                    enabled
                            ? "§aĐã cho phép " + option + " qua /pay."
                            : "§eĐã tắt quyền " + option + " qua /pay."
            );

            plugin.getSoundService().play(
                    player,
                    SoundCue.SUCCESS
            );

            SettingsMenuController settingsMenu =
                    plugin.getFeature(SettingsMenuController.class);

            if (settingsMenu != null) {
                settingsMenu.openMain(player);
            } else {
                player.closeInventory();
            }

        } catch (RuntimeException exception) {
            plugin.getLogger().warning(
                    "Could not update Pay preferences for "
                            + player.getName() + ": "
                            + exception.getMessage()
            );

            player.sendMessage(
                    "§cKhông thể lưu cài đặt Pay."
            );

            plugin.getSoundService().play(
                    player,
                    SoundCue.FAILURE
            );
        }
    }

    private ItemStack createItem(
            Material material,
            String title,
            boolean enabled,
            String description
    ) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();

        if (meta != null) {
            meta.setDisplayName(
                    (enabled ? "§a" : "§c")
                            + title
                            + ": "
                            + (enabled ? "§aBẬT" : "§cTẮT")
            );

            meta.setLore(List.of(
                    description,
                    enabled ? "§7Đang cho phép." : "§7Đang chặn.",
                    "§eNhấn để đổi trạng thái."
            ));

            item.setItemMeta(meta);
        }

        return item;
    }

    @Override
    public void disable() {
        if (repository != null) {
            PaySettingsAccess.unbind(repository);
            repository = null;
        }

        plugin = null;
    }
              }
