package vn.phuc.pscore.rank;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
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
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import vn.phuc.pscore.PSCore;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Player-facing rank information and official PS-SMP social links. */
public final class RankFeatureModule
        implements PSCore.FeatureModule, Listener, CommandExecutor {

    public static final String DISCORD_URL = "https://discord.gg/jYfbe97Qgx";
    public static final String TIKTOK_URL = "https://tiktok.com/@phc75930";
    public static final String YOUTUBE_URL = "https://www.youtube.com/@GiaPhut725";

    private PSCore plugin;

    @Override
    public void enable(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        Bukkit.getPluginManager().registerEvents(this, plugin);
        register("rank");
        register("discord");
        register("tiktok");
        register("youtube");
        plugin.getLogger().info("Rank information and social link commands enabled.");
    }

    private void register(String name) {
        PluginCommand command = plugin.getCommand(name);
        if (command == null) {
            throw new IllegalStateException(
                    "Command '" + name + "' is missing from plugin.yml.");
        }
        command.setExecutor(this);
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        String name = command.getName().toLowerCase(java.util.Locale.ROOT);
        if (args.length != 0) {
            sender.sendMessage("§eSử dụng: /" + name);
            return true;
        }

        switch (name) {
            case "rank" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage("§c/rank chỉ dành cho người chơi.");
                    return true;
                }
                openRankMenu(player);
            }
            case "discord" -> sendLink(sender, "Discord PS-SMP", DISCORD_URL);
            case "tiktok" -> sendLink(sender, "TikTok PS-SMP", TIKTOK_URL);
            case "youtube" -> sendLink(sender, "YouTube PS-SMP", YOUTUBE_URL);
            default -> sender.sendMessage("§cKhông nhận diện được lệnh.");
        }
        return true;
    }

    private void openRankMenu(Player player) {
        RankMenuHolder holder = new RankMenuHolder(player.getUniqueId());
        Inventory inventory = Bukkit.createInventory(
                holder,
                45,
                "§8Thông tin rank PS-SMP"
        );
        holder.bind(inventory);

        ItemStack filler = createItem(
                Material.GRAY_STAINED_GLASS_PANE,
                " ",
                List.of()
        );
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            inventory.setItem(slot, filler.clone());
        }

        inventory.setItem(4, createItem(
                Material.NAME_TAG,
                "§e§lRANK NGƯỜI CHƠI",
                List.of("§7Các rank người chơi có thể đăng ký hoặc nhận theo điều kiện.")));
        inventory.setItem(10, createItem(
                Material.PAPER,
                "§e§lMEDIA",
                List.of(
                        "§7Sáng tạo video/nội dung về PS-SMP.",
                        "§7Đăng trên các nền tảng mạng xã hội.",
                        "§aNhấn để xem cách nhận rank.")));
        inventory.setItem(12, createItem(
                Material.GOLD_INGOT,
                "§6§lDONATER",
                List.of(
                        "§7Donate ủng hộ server phát triển.",
                        "§7Cách xác nhận được hướng dẫn trên Discord.",
                        "§aNhấn để xem cách nhận rank.")));
        inventory.setItem(14, createItem(
                Material.BEACON,
                "§d§lBOOSTER",
                List.of(
                        "§7Dành cho thành viên đang boost Discord PS-SMP.",
                        "§7Được đồng bộ rank trong thời gian boost hợp lệ.",
                        "§aNhấn để xem điều kiện nhận rank.")));

        inventory.setItem(22, createItem(
                Material.SHIELD,
                "§b§lRANK HỆ THỐNG",
                List.of("§7Các vị trí được tuyển chọn theo nhu cầu và mức độ tin cậy.")));
        inventory.setItem(28, createItem(
                Material.IRON_CHESTPLATE,
                "§a§lHELPER",
                List.of("§7Hỗ trợ người chơi và tiếp nhận vấn đề.", "§aNhấn để xem nhiệm vụ và tuyển chọn.")));
        inventory.setItem(30, createItem(
                Material.REDSTONE,
                "§d§lSYSTEM",
                List.of("§7Hỗ trợ vận hành và theo dõi hệ thống.", "§aNhấn để xem nhiệm vụ và tuyển chọn.")));
        inventory.setItem(32, createItem(
                Material.ENDER_EYE,
                "§b§lSPECTATOR",
                List.of("§7Giám sát hoạt động và báo cáo vi phạm.", "§aNhấn để xem nhiệm vụ và tuyển chọn.")));

        inventory.setItem(40, createItem(
                Material.COMPASS,
                "§9Discord PS-SMP",
                List.of("§7Thông tin chi tiết và liên hệ.", "§eNhấn để mở Discord.")));
        inventory.setItem(44, createItem(
                Material.BARRIER,
                "§cĐóng",
                List.of("§7Đóng menu rank.")));

        player.openInventory(inventory);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof RankMenuHolder holder)) {
            return;
        }

        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)
                || !holder.playerId().equals(player.getUniqueId())
                || event.getClickedInventory() != top) {
            return;
        }

        switch (event.getRawSlot()) {
            case 10 -> showMediaDetails(player);
            case 12 -> showDonaterDetails(player);
            case 14 -> showBoosterDetails(player);
            case 28 -> showSystemRankDetails(player, "HELPER");
            case 30 -> showSystemRankDetails(player, "SYSTEM");
            case 32 -> showSystemRankDetails(player, "SPECTATOR");
            case 40 -> sendLink(player, "Discord PS-SMP", DISCORD_URL);
            case 44 -> player.closeInventory();
            default -> {
                // Decorative menu slot.
            }
        }
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof RankMenuHolder) {
            event.setCancelled(true);
        }
    }

    private void showMediaDetails(Player player) {
        player.closeInventory();
        player.sendMessage("§e§lRANK MEDIA");
        player.sendMessage("§7Dành cho người quay/dựng video, clip hoặc nội dung giới thiệu và trải nghiệm PS-SMP.");
        player.sendMessage("§7Bạn cần đăng nội dung về server trên các nền tảng mạng xã hội và gửi liên kết để được xem xét.");
        player.sendMessage("§7Tiêu chí, cách đăng ký và xác minh chi tiết được công bố trên Discord.");
        sendLink(player, "Discord để xem hướng dẫn Media", DISCORD_URL);
    }

    private void showDonaterDetails(Player player) {
        player.closeInventory();
        player.sendMessage("§6§lRANK DONATER");
        player.sendMessage("§7Dành cho người chơi donate/ủng hộ để server có thêm nguồn lực duy trì và phát triển.");
        player.sendMessage("§7Cách donate, xác nhận đóng góp và nhận rank được hướng dẫn trên Discord.");
        sendLink(player, "Discord để xem hướng dẫn Donater", DISCORD_URL);
    }

    private void showBoosterDetails(Player player) {
        player.closeInventory();
        player.sendMessage("§d§lRANK BOOSTER");
        player.sendMessage("§7Bạn cần đang boost máy chủ Discord PS-SMP để nhận rank Booster.");
        player.sendMessage("§7Bot sẽ kiểm tra trạng thái boost thực tế và đồng bộ rank Discord + Minecraft.");
        player.sendMessage("§7Rank Booster có thời hạn 30 ngày; khi hết hạn, hệ thống sẽ thu hồi rank nếu không được cấp lại.");
        sendLink(player, "Discord PS-SMP để xem trạng thái Booster", DISCORD_URL);
    }

    private void showSystemRankDetails(Player player, String rank) {
        player.closeInventory();
        player.sendMessage("§b§lRANK " + rank);
        switch (rank) {
            case "HELPER" -> {
                player.sendMessage("§7Nhiệm vụ: hỗ trợ người chơi, giải đáp thắc mắc, tiếp nhận báo lỗi và chuyển vấn đề đến người phụ trách.");
                player.sendMessage("§7Tuyển chọn theo nhu cầu server, thái độ, trách nhiệm và khả năng hỗ trợ cộng đồng.");
            }
            case "SYSTEM" -> {
                player.sendMessage("§7Nhiệm vụ: hỗ trợ theo dõi vận hành, kiểm tra tính năng và báo cáo sự cố hệ thống trong phạm vi được giao.");
                player.sendMessage("§7Được Owner tuyển chọn dựa trên độ tin cậy, hiểu biết và khả năng xử lý công việc.");
            }
            case "SPECTATOR" -> {
                player.sendMessage("§7Nhiệm vụ: giám sát hoạt động, ghi nhận tình huống bất thường và báo cáo vi phạm cho người phụ trách.");
                player.sendMessage("§7Được tuyển chọn khi cần người giám sát có trách nhiệm và đáng tin cậy.");
            }
            default -> player.sendMessage("§7Vị trí hệ thống được tuyển chọn theo nhu cầu thực tế của server.");
        }
        player.sendMessage("§cRank hệ thống không mở tự do; việc tuyển chọn có tiêu chí và không dễ đạt.");
        sendLink(player, "Discord để xem thông tin tuyển chọn", DISCORD_URL);
    }

    private void sendLink(CommandSender sender, String label, String url) {
        sender.sendMessage("§b[PS-SMP] §f" + label + ":");
        if (sender instanceof Player player) {
            player.sendMessage(Component.text(url).clickEvent(ClickEvent.openUrl(url)));
        } else {
            sender.sendMessage(url);
        }
    }

    private ItemStack createItem(Material material, String title, List<String> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(title);
            meta.setLore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    @Override
    public void disable() {
        plugin = null;
    }

    private static final class RankMenuHolder implements InventoryHolder {
        private final UUID playerId;
        private Inventory inventory;

        private RankMenuHolder(UUID playerId) {
            this.playerId = playerId;
        }

        private UUID playerId() {
            return playerId;
        }

        private void bind(Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }
                    }
