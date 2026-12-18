package vn.phuc.pscore.info;

import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.endworld.EndWorldService;
import vn.phuc.pscore.role.RoleDisplayService;
import vn.phuc.pscore.sound.SoundCue;

import java.lang.management.ManagementFactory;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** Owner-only server information menu and restart confirmation action. */
public final class InfoMenuController
        implements Listener, CommandExecutor {

    private static final LegacyComponentSerializer LEGACY =
            LegacyComponentSerializer.legacySection();

    private final PSCore plugin;
    private final EndWorldService endWorld;
    private final RestartService restartService;

    private RoleDisplayService roles;

    public InfoMenuController(
            PSCore plugin,
            EndWorldService endWorld,
            RestartService restartService
    ) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.endWorld = Objects.requireNonNull(endWorld, "endWorld");
        this.restartService = Objects.requireNonNull(
                restartService,
                "restartService"
        );

        this.roles = plugin.requireFeature(RoleDisplayService.class);
    }

    public void register() {
        PluginCommand command = plugin.getCommand("info");

        if (command == null) {
            throw new IllegalStateException(
                    "Command 'info' is missing from plugin.yml."
            );
        }

        command.setExecutor(this);
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(
                    "Lệnh này chỉ dành cho Owner trong game."
            );
            return true;
        }

        if (!roles.isOwner(player)) {
            player.sendMessage(
                    "§cChỉ Owner mới được sử dụng /info."
            );
            return true;
        }

        if (args.length != 0) {
            player.sendMessage("§eSử dụng: /info");
            return true;
        }

        open(player);
        return true;
    }

    private void open(Player player) {
        InfoHolder holder = new InfoHolder();

        Inventory inventory = Bukkit.createInventory(
                holder,
                27,
                LEGACY.deserialize("§8PS-Smp §7» §bServer Info")
        );

        holder.inventory = inventory;

        set(
                inventory,
                10,
                Material.CLOCK,
                "§bTPS",
                List.of("§7Hiện tại: §f" + tpsText())
        );

        set(
                inventory,
                12,
                Material.PLAYER_HEAD,
                "§aNgười chơi",
                List.of(
                        "§7Online: §f" + Bukkit.getOnlinePlayers().size(),
                        "§7Tối đa: §f" + Bukkit.getMaxPlayers()
                )
        );

        set(
                inventory,
                14,
                Material.OAK_SIGN,
                "§eServer Address",
                List.of(
                        "§7Địa chỉ: §f"
                                + plugin.getConfigManager().getServerAddress()
                )
        );

        set(
                inventory,
                16,
                Material.PAPER,
                "§dUptime",
                List.of("§7Đã chạy: §f" + uptimeText())
        );

        set(
                inventory,
                22,
                Material.REDSTONE_BLOCK,
                restartService.isScheduled()
                        ? "§cĐang lên lịch restart"
                        : "§cRestart máy chủ",
                List.of(
                        "§7Cảnh báo trước 5 phút cho toàn server.",
                        restartService.isScheduled()
                                ? "§eCòn: "
                                        + restartService.getRemainingSeconds()
                                        + " giây"
                                : "§eNhấn để bắt đầu đếm ngược."
                )
        );

        set(
                inventory,
                24,
                endWorld.isEnabled()
                        ? Material.END_PORTAL_FRAME
                        : Material.BARRIER,
                "§5The End",
                List.of(
                        endWorld.isEnabled()
                                ? "§aĐang bật"
                                : "§cĐang tắt",
                        "§7Trạng thái thế giới The End"
                )
        );

        player.openInventory(inventory);
        plugin.getSoundService().play(player, SoundCue.GUI_OPEN);
    }

    private String tpsText() {
        try {
            double[] values = Bukkit.getServer().getTPS();

            if (values.length == 0) {
                return "Không khả dụng";
            }

            return String.format(
                    Locale.ROOT,
                    "%.1f / 20.0",
                    Math.min(20.0, values[0])
            );
        } catch (RuntimeException exception) {
            return "Không khả dụng";
        }
    }

    private String uptimeText() {
        long seconds = ManagementFactory
                .getRuntimeMXBean()
                .getUptime() / 1000L;

        long days = seconds / 86_400L;
        long hours = (seconds % 86_400L) / 3_600L;
        long minutes = (seconds % 3_600L) / 60L;

        return days + " ngày "
                + hours + " giờ "
                + minutes + " phút";
    }

    private void set(
            Inventory inventory,
            int slot,
            Material material,
            String name,
            List<String> lore
    ) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();

        if (meta != null) {
            meta.displayName(LEGACY.deserialize(name));
            meta.lore(
                    lore.stream()
                            .map(LEGACY::deserialize)
                            .toList()
            );
            item.setItemMeta(meta);
        }

        inventory.setItem(slot, item);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder()
                instanceof InfoHolder)) {
            return;
        }

        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)
                || event.getClickedInventory()
                != event.getView().getTopInventory()) {
            return;
        }

        if (!roles.isOwner(player)) {
            player.closeInventory();
            return;
        }

        if (event.getRawSlot() == 22) {
            if (!restartService.startCountdown()) {
                player.sendMessage(
                        "§eMáy chủ đã có lịch restart đang chạy."
                );
            } else {
                player.sendMessage(
                        "§aĐã lên lịch restart. Máy chủ sẽ cảnh báo trước 5 phút."
                );
            }

            plugin.getSoundService().play(player, SoundCue.SUCCESS);
            player.closeInventory();
            return;
        }

        if (event.getRawSlot() == 24) {
            boolean enabled = endWorld.setEnabled(
                    !endWorld.isEnabled()
            );

            if (!enabled) {
                player.sendMessage(
                        "§cKhông thể đổi trạng thái The End. "
                                + "Hãy kiểm tra world chính."
                );

                plugin.getSoundService().play(
                        player,
                        SoundCue.FAILURE
                );
            } else {
                player.sendMessage(
                        endWorld.isEnabled()
                                ? "§aThe End đã được bật."
                                : "§eThe End đã được tắt."
                );

                plugin.getSoundService().play(
                        player,
                        SoundCue.SUCCESS
                );
            }

            open(player);
        }
    }

    private static final class InfoHolder
            implements InventoryHolder {

        private Inventory inventory;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }
              }
