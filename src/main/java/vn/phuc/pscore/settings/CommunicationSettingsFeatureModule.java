package vn.phuc.pscore.settings;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.sound.SoundCue;

import java.util.List;
import java.util.Objects;

/** Adds independent communication preferences to the existing /setting menu. */
public final class CommunicationSettingsFeatureModule
        implements PSCore.FeatureModule, Listener {

    private static final int PUBLIC_CHAT_SLOT = 28;
    private static final int PRIVATE_MESSAGES_SLOT = 29;
    private static final int DEATH_ANNOUNCEMENTS_SLOT = 30;

    private PSCore plugin;
    private CommunicationSettingsService service;

    @Override
    public void enable(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");

        service = new CommunicationSettingsService(
                new CommunicationSettingsRepository(
                        plugin.getDatabaseManager()
                )
        );

        CommunicationSettingsAccess.bind(service);

        Bukkit.getPluginManager().registerEvents(this, plugin);

        for (Player player : Bukkit.getOnlinePlayers()) {
            service.get(player.getUniqueId());
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryOpen(InventoryOpenEvent event) {
        Inventory top = event.getView().getTopInventory();

        if (!(top.getHolder() instanceof SettingsMenuHolder holder)
                || holder.screen() != SettingsMenuHolder.Screen.MAIN) {
            return;
        }

        CommunicationSettings settings = service.get(holder.playerId());

        top.setItem(
                PUBLIC_CHAT_SLOT,
                createItem(
                        Material.PAPER,
                        "Nhận chat công khai",
                        settings.publicChatEnabled(),
                        "Tắt để không nhìn thấy chat công khai từ người khác.",
                        "Không ảnh hưởng tin nhắn riêng."
                )
        );

        top.setItem(
                PRIVATE_MESSAGES_SLOT,
                createItem(
                        Material.WRITABLE_BOOK,
                        "Nhận tin nhắn riêng",
                        settings.privateMessagesEnabled(),
                        "Tắt để từ chối /nr và /r từ người khác.",
                        "Không ảnh hưởng /block."
                )
        );

        top.setItem(
                DEATH_ANNOUNCEMENTS_SLOT,
                createItem(
                        Material.SKELETON_SKULL,
                        "Thông báo tử vong",
                        settings.deathAnnouncementsEnabled(),
                        "Bật hoặc tắt thông báo khi người chơi tử vong.",
                        "Độc lập với chat công khai."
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

        if (slot != PUBLIC_CHAT_SLOT
                && slot != PRIVATE_MESSAGES_SLOT
                && slot != DEATH_ANNOUNCEMENTS_SLOT) {
            return;
        }

        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)
                || !holder.playerId().equals(player.getUniqueId())) {
            return;
        }

        try {
            boolean enabled;
            String label;

            if (slot == PUBLIC_CHAT_SLOT) {
                enabled = service.togglePublicChat(player.getUniqueId());
                label = "nhận chat công khai";
            } else if (slot == PRIVATE_MESSAGES_SLOT) {
                enabled = service.togglePrivateMessages(
                        player.getUniqueId()
                );
                label = "nhận tin nhắn riêng";
            } else {
                enabled = service.toggleDeathAnnouncements(
                        player.getUniqueId()
                );
                label = "thông báo tử vong";
            }

            player.sendMessage(
                    enabled
                            ? "§aĐã bật " + label + "."
                            : "§eĐã tắt " + label + "."
            );

            plugin.getSoundService().play(
                    player,
                    SoundCue.SUCCESS
            );

            SettingsMenuController controller =
                    plugin.getFeature(SettingsMenuController.class);

            if (controller != null) {
                controller.openMain(player);
            } else {
                player.closeInventory();
            }

        } catch (RuntimeException exception) {
            plugin.getLogger().warning(
                    "Could not update communication settings for "
                            + player.getUniqueId() + ": "
                            + exception.getMessage()
            );

            player.sendMessage(
                    "§cKhông thể lưu cài đặt giao tiếp."
            );

            plugin.getSoundService().play(
                    player,
                    SoundCue.FAILURE
            );
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (service != null) {
            service.get(event.getPlayer().getUniqueId());
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        if (service != null) {
            service.unload(event.getPlayer().getUniqueId());
        }
    }

    private ItemStack createItem(
            Material material,
            String title,
            boolean enabled,
            String lineOne,
            String lineTwo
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
                    "§7" + lineOne,
                    "§7" + lineTwo,
                    "§eNhấn để đổi trạng thái."
            ));

            item.setItemMeta(meta);
        }

        return item;
    }

    @Override
    public void disable() {
        if (service != null) {
            CommunicationSettingsAccess.unbind(service);
            service.clear();
            service = null;
        }

        plugin = null;
    }
              }
