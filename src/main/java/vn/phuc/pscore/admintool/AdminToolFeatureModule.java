package vn.phuc.pscore.admintool;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.economy.Money;
import vn.phuc.pscore.economy.MoneyFormatter;
import vn.phuc.pscore.role.RoleDisplayService;
import vn.phuc.pscore.sound.SoundCue;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Owner-only Top 10 menus and persistent public leaderboard TextDisplays. */
public final class AdminToolFeatureModule
        implements PSCore.FeatureModule, Listener, CommandExecutor {

    private static final int MAIN_SIZE = 27;
    private static final int BOARD_SIZE = 54;
    private static final int[] ENTRY_SLOTS = {
            10, 11, 12, 13, 14, 15, 16, 19, 20, 21
    };
    private static final long REFRESH_TICKS = 20L * 60L;

    private PSCore plugin;
    private RoleDisplayService roles;
    private AdminToolLeaderboardRepository repository;
    private File file;
    private YamlConfiguration data;
    private NamespacedKey boardKey;
    private BukkitTask refreshTask;

    @Override
    public void enable(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.roles = plugin.requireFeature(RoleDisplayService.class);
        this.repository = new AdminToolLeaderboardRepository(
                plugin.getDatabaseManager()
        );
        this.file = new File(plugin.getDataFolder(), "admintool.yml");
        this.boardKey = new NamespacedKey(plugin, "admin_tool_board");
        loadData();

        PluginCommand command = plugin.getCommand("admintool");
        if (command == null) {
            throw new IllegalStateException(
                    "Command 'admintool' is missing from plugin.yml."
            );
        }
        command.setExecutor(this);
        Bukkit.getPluginManager().registerEvents(this, plugin);

        Bukkit.getScheduler().runTaskLater(
                plugin,
                this::refreshHolograms,
                20L
        );
        refreshTask = Bukkit.getScheduler().runTaskTimer(
                plugin,
                this::refreshHolograms,
                REFRESH_TICKS,
                REFRESH_TICKS
        );
        plugin.getLogger().info("Owner AdminTool Top 10 boards enabled.");
    }

    private void loadData() {
        if (!file.exists()) {
            try {
                if (!plugin.getDataFolder().exists()
                        && !plugin.getDataFolder().mkdirs()) {
                    throw new IOException("Could not create PSCore data folder.");
                }
                if (!file.createNewFile()) {
                    throw new IOException("Could not create admintool.yml.");
                }
            } catch (IOException exception) {
                throw new IllegalStateException(
                        "Could not create admintool.yml.",
                        exception
                );
            }
        }
        data = YamlConfiguration.loadConfiguration(file);
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Lệnh này chỉ dành cho Owner trong game.");
            return true;
        }
        if (!roles.isOwner(player)) {
            player.sendMessage("§cChỉ Owner mới được sử dụng /admintool.");
            return true;
        }
        if (args.length != 0) {
            player.sendMessage("§eSử dụng: /admintool");
            return true;
        }
        openMain(player);
        return true;
    }

    private void openMain(Player player) {
        ToolHolder holder = new ToolHolder(player.getUniqueId(), null);
        Inventory inventory = Bukkit.createInventory(
                holder,
                MAIN_SIZE,
                "§8PS-SMP §7» §6AdminTool"
        );
        holder.bind(inventory);
        fill(inventory);

        inventory.setItem(10, item(
                Material.GOLD_INGOT,
                "§6§lTOP 10 TIỀN",
                "§7Xếp hạng theo số dư hiện tại."
        ));
        inventory.setItem(11, item(
                Material.CLOCK,
                "§b§lTOP 10 THỜI GIAN CHƠI",
                "§7Tổng thời gian đã chơi."
        ));
        inventory.setItem(12, item(
                Material.DIAMOND_SWORD,
                "§c§lTOP 10 KILLS",
                "§7Tổng số mạng hạ gục."
        ));
        inventory.setItem(14, item(
                Material.EMERALD,
                "§a§lTOP 10 BÁN VẬT PHẨM",
                "§7Tổng tiền nhận từ hệ thống bán."
        ));
        inventory.setItem(15, item(
                Material.CHEST,
                "§e§lTOP 10 CHI TIÊU SHOP",
                "§7Tổng tiền đã dùng để mua trong Shop."
        ));
        player.openInventory(inventory);
        plugin.getSoundService().play(player, SoundCue.GUI_OPEN);
    }

    private void openBoard(
            Player player,
            AdminToolLeaderboardRepository.Board board
    ) {
        List<AdminToolLeaderboardRepository.Entry> entries;
        AdminToolLeaderboardRepository.Rank personalRank;
        try {
            entries = repository.top(board, 10);
            personalRank = repository.rank(
                    board,
                    player.getUniqueId()
            ).orElse(null);
        } catch (RuntimeException exception) {
            player.sendMessage("§cKhông thể tải bảng " + board.label() + ".");
            plugin.getLogger().warning(
                    "AdminTool leaderboard error: " + exception.getMessage()
            );
            return;
        }

        ToolHolder holder = new ToolHolder(player.getUniqueId(), board);
        Inventory inventory = Bukkit.createInventory(
                holder,
                BOARD_SIZE,
                "§8AdminTool §7» §6" + board.label()
        );
        holder.bind(inventory);
        fill(inventory);
        inventory.setItem(4, item(
                Material.NETHER_STAR,
                "§6§l" + board.hologramTitle(),
                "§7Bảng công khai tự cập nhật mỗi phút.",
                "§7Dòng xếp hạng của bạn chỉ hiện trong menu riêng."
        ));

        for (int index = 0; index < entries.size(); index++) {
            AdminToolLeaderboardRepository.Entry entry = entries.get(index);
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            ItemMeta raw = head.getItemMeta();
            if (raw instanceof SkullMeta meta) {
                OfflinePlayer offline = Bukkit.getOfflinePlayer(entry.playerId());
                meta.setOwningPlayer(offline);
                meta.setDisplayName(
                        "§e#" + (index + 1) + " §f" + entry.playerName()
                );
                meta.setLore(List.of("§7" + formatValue(board, entry.value())));
                head.setItemMeta(meta);
            }
            inventory.setItem(ENTRY_SLOTS[index], head);
        }
        if (entries.isEmpty()) {
            inventory.setItem(13, item(
                    Material.BARRIER,
                    "§cChưa có dữ liệu",
                    "§7Chưa có người chơi nào có giá trị trên bảng này."
            ));
        }

        if (personalRank == null) {
            inventory.setItem(31, item(
                    Material.PLAYER_HEAD,
                    "§b§lHẠNG RIÊNG CỦA BẠN",
                    "§7Bạn chưa có dữ liệu trên bảng này."
            ));
        } else {
            ItemStack ownHead = new ItemStack(Material.PLAYER_HEAD);
            ItemMeta raw = ownHead.getItemMeta();
            if (raw instanceof SkullMeta meta) {
                meta.setOwningPlayer(player);
                meta.setDisplayName("§b§lHẠNG RIÊNG CỦA BẠN");
                meta.setLore(List.of(
                        "§7Xếp hạng: §e#" + personalRank.position(),
                        "§7Giá trị: §6" + formatValue(board, personalRank.value())
                ));
                ownHead.setItemMeta(meta);
            }
            inventory.setItem(31, ownHead);
        }

        inventory.setItem(45, item(
                Material.GLOWSTONE,
                "§a§lĐẶT HOLOGRAM TẠI ĐÂY",
                "§7Đặt hoặc di chuyển bảng công khai",
                "§7đến vị trí hiện tại của bạn."
        ));
        inventory.setItem(47, item(
                Material.BARRIER,
                "§c§lXÓA HOLOGRAM",
                "§7Gỡ bảng công khai và xóa vị trí đã lưu."
        ));
        inventory.setItem(49, item(
                Material.ARROW,
                "§e§lQUAY LẠI",
                "§7Trở về menu AdminTool."
        ));
        inventory.setItem(53, item(
                Material.CLOCK,
                "§b§lLÀM MỚI",
                "§7Tải lại Top 10 và hạng của bạn."
        ));

        player.openInventory(inventory);
        plugin.getSoundService().play(player, SoundCue.GUI_OPEN);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof ToolHolder holder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)
                || !holder.viewerId().equals(player.getUniqueId())
                || event.getClickedInventory() != top) {
            return;
        }
        if (!roles.isOwner(player)) {
            player.closeInventory();
            player.sendMessage("§cChỉ Owner mới được sử dụng AdminTool.");
            return;
        }

        plugin.getSoundService().play(player, SoundCue.GUI_CLICK);
        int slot = event.getRawSlot();
        if (holder.board() == null) {
            AdminToolLeaderboardRepository.Board selected = boardAtMainSlot(slot);
            if (selected != null) {
                openBoard(player, selected);
            }
            return;
        }

        switch (slot) {
            case 45 -> setHologram(player, holder.board());
            case 47 -> removeHologram(player, holder.board());
            case 49 -> openMain(player);
            case 53 -> openBoard(player, holder.board());
            default -> { }
        }
    }

    private AdminToolLeaderboardRepository.Board boardAtMainSlot(int slot) {
        return switch (slot) {
            case 10 -> AdminToolLeaderboardRepository.Board.MONEY;
            case 11 -> AdminToolLeaderboardRepository.Board.PLAYTIME;
            case 12 -> AdminToolLeaderboardRepository.Board.KILLS;
            case 14 -> AdminToolLeaderboardRepository.Board.SELL_REVENUE;
            case 15 -> AdminToolLeaderboardRepository.Board.SHOP_SPENDING;
            default -> null;
        };
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof ToolHolder) {
            event.setCancelled(true);
        }
    }

    private void setHologram(
            Player player,
            AdminToolLeaderboardRepository.Board board
    ) {
        // Remove the previous entity before replacing its saved location. This also
        // loads its old chunk so an entity in an unloaded chunk cannot be duplicated.
        removeTaggedEntities(board);
        Location location = player.getLocation().clone().add(0.0, 2.0, 0.0);
        String path = "boards." + board.key() + ".";
        data.set(path + "world", location.getWorld().getName());
        data.set(path + "x", location.getX());
        data.set(path + "y", location.getY());
        data.set(path + "z", location.getZ());
        data.set(path + "yaw", location.getYaw());
        data.set(path + "pitch", location.getPitch());
        saveData();
        refreshHologram(board);
        player.sendMessage(
                "§aĐã đặt/cập nhật hologram "
                        + board.label() + " tại vị trí của bạn."
        );
        plugin.getSoundService().play(player, SoundCue.SUCCESS);
        openBoard(player, board);
    }

    private void removeHologram(
            Player player,
            AdminToolLeaderboardRepository.Board board
    ) {
        removeTaggedEntities(board);
        data.set("boards." + board.key(), null);
        saveData();
        player.sendMessage(
                "§eĐã xóa hologram " + board.label() + " và vị trí đã lưu."
        );
        plugin.getSoundService().play(player, SoundCue.SUCCESS);
        openBoard(player, board);
    }

    private void refreshHolograms() {
        if (plugin == null || data == null || repository == null) {
            return;
        }
        for (AdminToolLeaderboardRepository.Board board
                : AdminToolLeaderboardRepository.Board.values()) {
            try {
                refreshHologram(board);
            } catch (RuntimeException exception) {
                plugin.getLogger().warning(
                        "Could not refresh AdminTool " + board.key()
                                + " hologram: " + exception.getMessage()
                );
            }
        }
    }

    private void refreshHologram(
            AdminToolLeaderboardRepository.Board board
    ) {
        String path = "boards." + board.key() + ".";
        String worldName = data.getString(path + "world");
        if (worldName == null || worldName.isBlank()) {
            return;
        }
        World world = Bukkit.getWorld(worldName);
        if (world == null) {
            return;
        }

        Location location = new Location(
                world,
                data.getDouble(path + "x"),
                data.getDouble(path + "y"),
                data.getDouble(path + "z"),
                (float) data.getDouble(path + "yaw"),
                (float) data.getDouble(path + "pitch")
        );

        // Ensure a previously persisted TextDisplay in an unloaded target chunk
        // is loaded before searching; otherwise each refresh could create a duplicate.
        world.getChunkAt(
                location.getBlockX() >> 4,
                location.getBlockZ() >> 4
        ).load();

        TextDisplay display = findTagged(board);
        if (display == null) {
            display = world.spawn(location, TextDisplay.class);
            display.getPersistentDataContainer().set(
                    boardKey,
                    PersistentDataType.STRING,
                    board.key()
            );
        } else {
            display.teleport(location);
        }
        display.setText(renderHologram(board));
        display.setBillboard(org.bukkit.entity.Display.Billboard.CENTER);
        display.setSeeThrough(true);
        display.setShadowed(true);
        display.setPersistent(true);
        display.setInvulnerable(true);
        display.setGravity(false);
        display.setLineWidth(400);
    }

    private TextDisplay findTagged(
            AdminToolLeaderboardRepository.Board board
    ) {
        TextDisplay found = null;
        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : world.getEntities()) {
                if (!(entity instanceof TextDisplay display)) {
                    continue;
                }
                String stored = display.getPersistentDataContainer().get(
                        boardKey,
                        PersistentDataType.STRING
                );
                if (!board.key().equals(stored)) {
                    continue;
                }
                if (found == null) {
                    found = display;
                } else {
                    display.remove();
                }
            }
        }
        return found;
    }

    private void removeTaggedEntities(
            AdminToolLeaderboardRepository.Board board
    ) {
        String path = "boards." + board.key() + ".";
        String worldName = data.getString(path + "world");
        if (worldName != null) {
            World storedWorld = Bukkit.getWorld(worldName);
            if (storedWorld != null) {
                int chunkX = ((int) Math.floor(data.getDouble(path + "x"))) >> 4;
                int chunkZ = ((int) Math.floor(data.getDouble(path + "z"))) >> 4;
                storedWorld.getChunkAt(chunkX, chunkZ).load();
            }
        }
        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : new ArrayList<>(world.getEntities())) {
                if (entity instanceof TextDisplay display) {
                    String stored = display.getPersistentDataContainer().get(
                            boardKey,
                            PersistentDataType.STRING
                    );
                    if (board.key().equals(stored)) {
                        display.remove();
                    }
                }
            }
        }
    }

    private String renderHologram(
            AdminToolLeaderboardRepository.Board board
    ) {
        List<AdminToolLeaderboardRepository.Entry> entries =
                repository.top(board, 10);
        StringBuilder text = new StringBuilder("§6§l")
                .append(board.hologramTitle())
                .append("\n§7Cập nhật tự động mỗi phút\n");
        if (entries.isEmpty()) {
            return text.append("§7Chưa có dữ liệu").toString();
        }
        for (int index = 0; index < entries.size(); index++) {
            AdminToolLeaderboardRepository.Entry entry = entries.get(index);
            text.append("§e#").append(index + 1)
                    .append(" §f").append(entry.playerName())
                    .append(" §8- §a")
                    .append(formatValue(board, entry.value()));
            if (index + 1 < entries.size()) {
                text.append('\n');
            }
        }
        return text.toString();
    }

    private String formatValue(
            AdminToolLeaderboardRepository.Board board,
            long value
    ) {
        return switch (board) {
            case MONEY, SELL_REVENUE, SHOP_SPENDING ->
                    MoneyFormatter.format(Money.of(value));
            case PLAYTIME -> formatPlaytime(value);
            case KILLS -> value + " kills";
        };
    }

    private String formatPlaytime(long seconds) {
        long days = seconds / 86_400L;
        long hours = (seconds % 86_400L) / 3_600L;
        long minutes = (seconds % 3_600L) / 60L;
        if (days > 0L) {
            return days + " ngày " + hours + " giờ";
        }
        if (hours > 0L) {
            return hours + " giờ " + minutes + " phút";
        }
        return minutes + " phút";
    }

    private void fill(Inventory inventory) {
        ItemStack pane = item(Material.GRAY_STAINED_GLASS_PANE, "§8 ");
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            inventory.setItem(slot, pane);
        }
    }

    private ItemStack item(
            Material material,
            String name,
            String... lore
    ) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            if (lore.length > 0) {
                meta.setLore(List.of(lore));
            }
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private void saveData() {
        try {
            data.save(file);
        } catch (IOException exception) {
            throw new IllegalStateException(
                    "Could not save admintool.yml.",
                    exception
            );
        }
    }

    @Override
    public void disable() {
        if (refreshTask != null) {
            refreshTask.cancel();
            refreshTask = null;
        }
        plugin = null;
        roles = null;
        repository = null;
        data = null;
        file = null;
        boardKey = null;
    }

    private static final class ToolHolder implements InventoryHolder {
        private final UUID viewerId;
        private final AdminToolLeaderboardRepository.Board board;
        private Inventory inventory;

        private ToolHolder(
                UUID viewerId,
                AdminToolLeaderboardRepository.Board board
        ) {
            this.viewerId = viewerId;
            this.board = board;
        }

        private void bind(Inventory inventory) {
            this.inventory = inventory;
        }

        private UUID viewerId() {
            return viewerId;
        }

        private AdminToolLeaderboardRepository.Board board() {
            return board;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }
}
