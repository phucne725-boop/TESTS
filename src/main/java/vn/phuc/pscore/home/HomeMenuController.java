package vn.phuc.pscore.home;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.Location;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.teleport.TeleportListener;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public final class HomeMenuController
        implements PSCore.FeatureModule, Listener {

    private static final int[] HOME_SLOTS = {10, 13, 16};
    private static final int CLOSE_SLOT = 22;

    private static final Map<Integer, String> HOME_KEYS = Map.of(
            10, "home1",
            13, "home2",
            16, "home3"
    );

    private PSCore plugin;
    private HomeService homeService;

    public HomeMenuController() {
    }

    @Override
    public void enable(PSCore plugin) {
        this.plugin = plugin;

        homeService = new HomeService(
                new SqliteHomeRepository(
                        plugin.getDatabaseManager()
                )
        );

        PluginCommand command = plugin.getCommand("home");
        if (command == null) {
            throw new IllegalStateException(
                    "Command 'home' is missing from plugin.yml."
            );
        }

        command.setExecutor((sender, ignored, label, args) -> {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(
                        "Lệnh này chỉ dành cho người chơi."
                );
                return true;
            }

            open(player);
            return true;
        });

        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    public void open(Player player) {
        HomeMenuHolder holder = new HomeMenuHolder(
                player.getUniqueId()
        );

        Inventory inventory = Bukkit.createInventory(
                holder,
                27,
                ChatColor.DARK_GRAY + "Nhà của bạn"
        );

        holder.setInventory(inventory);

        ItemStack filler = createItem(
                Material.GRAY_STAINED_GLASS_PANE,
                " ",
                List.of()
        );

        for (int slot = 0; slot < inventory.getSize(); slot++) {
            inventory.setItem(slot, filler);
        }

        inventory.setItem(
                4,
                createItem(
                        Material.BOOK,
                        "§e§lHướng dẫn",
                        List.of(
                                "§7- Nhấn vào ô trống để đặt nhà.",
                                "§7- Nhấn trái vào nhà để dịch chuyển.",
                                "§7- Nhấn phải vào nhà để xóa."
                        )
                )
        );

        List<HomeLocation> homes = homeService.getHomes(
                player.getUniqueId()
        );

        for (int slot : HOME_SLOTS) {
            String key = HOME_KEYS.get(slot);
            Optional<HomeLocation> home = homes.stream()
                    .filter(value -> value.homeKey().equals(key))
                    .findFirst();

            int index = slot == 10 ? 1 : slot == 13 ? 2 : 3;

            if (home.isPresent()) {
                HomeLocation value = home.get();

                inventory.setItem(
                        slot,
                        createItem(
                                Material.RED_BED,
                                "§a§lNhà " + index,
                                List.of(
                                        "§7Thế giới: §f" + value.worldName(),
                                        "§7Tọa độ: §f"
                                                + format(value.x()) + ", "
                                                + format(value.y()) + ", "
                                                + format(value.z()),
                                        "",
                                        "§eNhấn trái: dịch chuyển",
                                        "§cNhấn phải: xóa nhà"
                                )
                        )
                );
            } else {
                inventory.setItem(
                        slot,
                        createItem(
                                Material.WHITE_BED,
                                "§a§lĐặt nhà " + index,
                                List.of(
                                        "§7Lưu vị trí hiện tại của bạn.",
                                        "",
                                        "§eNhấn để đặt nhà."
                                )
                        )
                );
            }
        }

        inventory.setItem(
                CLOSE_SLOT,
                createItem(
                        Material.BARRIER,
                        "§cĐóng",
                        List.of("§7Đóng menu nhà.")
                )
        );

        player.openInventory(inventory);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder()
                instanceof HomeMenuHolder holder)) {
            return;
        }

        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }

        if (!holder.getOwnerId().equals(player.getUniqueId())) {
            return;
        }

        int slot = event.getRawSlot();

        if (slot < 0 || slot >= event.getView().getTopInventory().getSize()) {
            return;
        }

        if (slot == CLOSE_SLOT) {
            player.closeInventory();
            return;
        }

        String homeKey = HOME_KEYS.get(slot);
        if (homeKey == null) {
            return;
        }

        Optional<HomeLocation> existing = homeService.find(
                player.getUniqueId(),
                homeKey
        );

        if (existing.isEmpty()) {
            if (!event.isLeftClick()) {
                return;
            }

            try {
                homeService.setHome(
                        player.getUniqueId(),
                        homeKey,
                        player.getLocation()
                );

                player.sendMessage(
                        "§aĐã đặt Nhà "
                                + homeKey.substring(homeKey.length() - 1)
                                + " tại vị trí hiện tại."
                );

                open(player);

            } catch (IllegalStateException exception) {
                player.sendMessage("§c" + exception.getMessage());
            } catch (RuntimeException exception) {
                plugin.getLogger().warning(
                        "Could not set home for "
                                + player.getUniqueId()
                                + ": " + exception.getMessage()
                );
                player.sendMessage("§cKhông thể đặt nhà lúc này.");
            }
            return;
        }

        if (event.isRightClick()) {
            try {
                boolean deleted = homeService.deleteHome(
                        player.getUniqueId(),
                        homeKey
                );

                if (deleted) {
                    player.sendMessage("§aĐã xóa nhà.");
                    open(player);
                }

            } catch (RuntimeException exception) {
                player.sendMessage("§cKhông thể xóa nhà lúc này.");
            }
            return;
        }

        HomeLocation home = existing.get();
        World world = Bukkit.getWorld(home.worldId());

        if (world == null) {
            world = Bukkit.getWorld(home.worldName());
        }

        if (world == null) {
            player.sendMessage(
                    "§cThế giới chứa nhà này hiện không tồn tại hoặc chưa được tải."
            );
            return;
        }

        Location destination = home.toLocation(world);

        TeleportListener teleport = plugin.getFeature(
                TeleportListener.class
        );

        if (teleport == null) {
            player.sendMessage(
                    "§cHệ thống dịch chuyển hiện chưa sẵn sàng."
            );
            return;
        }

        teleport.getCountdownService().start(
                player,
                destination,
                "nhà của bạn"
        );

        player.closeInventory();
    }

    private ItemStack createItem(
            Material material,
            String name,
            List<String> lore
    ) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();

        if (meta != null) {
            meta.setDisplayName(name);
            meta.setLore(lore);
            item.setItemMeta(meta);
        }

        return item;
    }

    private String format(double value) {
        return String.format(
                java.util.Locale.US,
                "%.1f",
                value
        );
    }
              }
