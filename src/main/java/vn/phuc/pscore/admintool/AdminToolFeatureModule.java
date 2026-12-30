
package vn.phuc.pscore.admintool;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.ConfigurationSection;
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
import vn.phuc.pscore.npc.NpcManagementFeatureModule;
import vn.phuc.pscore.admintool.AdminToolLeaderboardRepository.Board;
import vn.phuc.pscore.admintool.AdminToolLeaderboardRepository.Entry;
import vn.phuc.pscore.admintool.AdminToolLeaderboardRepository.Rank;
import vn.phuc.pscore.economy.Money;
import vn.phuc.pscore.economy.MoneyFormatter;
import vn.phuc.pscore.cluster.ClusterId;
import vn.phuc.pscore.role.RoleDisplayService;
import vn.phuc.pscore.sound.SoundCue;
import vn.phuc.pscore.text.TextFeatureModule;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Owner-only AdminTool categories and Top 10 management. */
public final class AdminToolFeatureModule
        implements PSCore.FeatureModule, Listener, CommandExecutor {

    private static final int MAIN_SIZE = 54;
    private static final int BOARD_SIZE = 54;
    private static final int[] ENTRY_SLOTS = {
            10, 11, 12, 13, 14, 15, 16, 19, 20, 21
    };
    private static final long REFRESH_TICKS = 20L * 60L;

    private static final Map<String, String> LEGACY_BOARD_KEYS = Map.of(
            "money", "eco-money",
            "playtime", "eco-playtime",
            "kills", "eco-kills",
            "sell", "eco-sell",
            "shop", "eco-shop"
    );

    private PSCore plugin;
    private RoleDisplayService roles;
    private AdminToolLeaderboardRepository repository;
    private TextFeatureModule textFeature;
    private AdminToolMoreMenu moreMenu;
    private AdminToolTextMenu textMenu;
    private NamespacedKey legacyBoardKey;
    private BukkitTask refreshTask;

    @Override
    public void enable(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.roles = plugin.requireFeature(RoleDisplayService.class);
        this.repository = new AdminToolLeaderboardRepository(
                plugin.getDatabaseManager()
        );
        this.textFeature = plugin.requireFeature(TextFeatureModule.class);
        this.moreMenu = new AdminToolMoreMenu(
                plugin,
                roles,
                plugin.requireFeature(NpcManagementFeatureModule.class),
                this::openManagementMenu
        );
        this.textMenu = new AdminToolTextMenu(
                plugin,
                roles,
                textFeature,
                this::openManagementMenu
        );
        Bukkit.getPluginManager().registerEvents(moreMenu, plugin);
        Bukkit.getPluginManager().registerEvents(textMenu, plugin);
        this.legacyBoardKey = new NamespacedKey(plugin, "admin_tool_board");

        migrateLegacyHolograms();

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
        plugin.getLogger().info(
                "Owner AdminTool leaderboards enabled through TextFeatureModule."
        );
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
            player.sendMessage(
                    "§cChỉ Owner mới được sử dụng /admintool."
            );
            return true;
        }
        if (args.length != 0) {
            player.sendMessage("§eSử dụng: /admintool");
            return true;
        }
        openMain(player);
        return true;
    }

    /** Root menu: the two tool groups requested for /admintool. */
    private void openMain(Player player) {
        CategoryHolder holder = new CategoryHolder(
                player.getUniqueId(),
                CategoryView.ROOT
        );
        Inventory inventory = Bukkit.createInventory(
                holder,
                27,
                "§8PS-SMP §7» §6AdminTool"
        );
        holder.bind(inventory);
        fill(inventory);
        inventory.setItem(4, item(
                Material.NETHER_STAR,
                "§6§lADMIN TOOL",
                "§7Chọn một trong hai nhóm công cụ."
        ));
        inventory.setItem(11, item(
                Material.COMPASS,
                "§b§lNHÓM 1: NPC / TEXT / TOP",
                "§7Thêm hoặc xóa NPC.",
                "§7Thêm, sửa, di chuyển hoặc xóa Text.",
                "§7Chọn và quản lý các bảng Top 10.",
                "§eNhấn để mở nhóm công cụ."
        ));
        inventory.setItem(15, item(
                Material.BRICKS,
                "§a§lNHÓM 2: BUILDING",
                "§7Bật bộ công cụ xây dựng tại Spawn.",
                "§7Chọn, Fill hình, lưu và paste công trình.",
                "§eNhấn để mở nhóm công cụ."
        ));
        player.openInventory(inventory);
        plugin.getSoundService().play(player, SoundCue.GUI_OPEN);
    }

    private void openManagementMenu(Player player) {
        CategoryHolder holder = new CategoryHolder(
                player.getUniqueId(),
                CategoryView.MANAGEMENT
        );
        Inventory inventory = Bukkit.createInventory(
                holder,
                27,
                "§8AdminTool §7» §bQuản lý"
        );
        holder.bind(inventory);
        fill(inventory);
        inventory.setItem(4, item(
                Material.COMPASS,
                "§b§lNPC / TEXT / TOP",
                "§7Chọn chức năng muốn quản lý."
        ));
        inventory.setItem(10, item(
                Material.GOLD_INGOT,
                "§6§lTOP 10",
                "§7Chọn bảng Top, đặt hoặc xóa bảng hiển thị."
        ));
        inventory.setItem(13, item(
                Material.VILLAGER_SPAWN_EGG,
                "§a§lNPC",
                "§7Thêm hoặc xóa NPC Eco và Survival."
        ));
        inventory.setItem(16, item(
                Material.NAME_TAG,
                "§b§lTEXT",
                "§7Thêm, sửa, di chuyển hoặc xóa chữ nổi."
        ));
        inventory.setItem(22, item(Material.ARROW, "§eQuay lại AdminTool"));
        player.openInventory(inventory);
        plugin.getSoundService().play(player, SoundCue.GUI_OPEN);
    }

    private void openBuildingMenu(Player player) {
        CategoryHolder holder = new CategoryHolder(
                player.getUniqueId(),
                CategoryView.BUILDING
        );
        Inventory inventory = Bukkit.createInventory(
                holder,
                27,
                "§8AdminTool §7» §aBuilding"
        );
        holder.bind(inventory);
        fill(inventory);
        inventory.setItem(4, item(
                Material.BRICKS,
                "§a§lBUILDING",
                "§7Công cụ xây dựng Spawn Eco và Survival."
        ));
        inventory.setItem(10, item(
                Material.LIME_DYE,
                "§a§lMỞ CÔNG CỤ XÂY DỰNG",
                "§7Tự chuyển đến Spawn của cụm hiện tại.",
                "§7Mở hotbar công cụ để xây dựng."
        ));
        inventory.setItem(12, item(
                Material.RED_DYE,
                "§c§lKHÓA BUILDING",
                "§7Khôi phục túi đồ và khóa quyền xây dựng."
        ));
        inventory.setItem(14, item(
                Material.COMPASS,
                "§b§lĐẶT SPAWN ECO",
                "§7Lưu vị trí và hướng nhìn hiện tại.",
                "§7Bạn phải đứng trong Eco Spawn world."
        ));
        inventory.setItem(16, item(
                Material.COMPASS,
                "§a§lĐẶT SPAWN SURVIVAL",
                "§7Lưu vị trí và hướng nhìn hiện tại.",
                "§7Bạn phải đứng trong Survival Spawn world."
        ));
        inventory.setItem(22, item(Material.ARROW, "§eQuay lại AdminTool"));
        player.openInventory(inventory);
        plugin.getSoundService().play(player, SoundCue.GUI_OPEN);
    }

    private void openTopBoardsMenu(Player player) {
        ToolHolder holder = new ToolHolder(
                player.getUniqueId(),
                null
        );
        Inventory inventory = Bukkit.createInventory(
                holder,
                MAIN_SIZE,
                "§8AdminTool §7» §6Top 10"
        );
        holder.bind(inventory);
        fill(inventory);

        inventory.setItem(4, item(
                Material.NETHER_STAR,
                "§6§lQUẢN LÝ TOP 10",
                "§7Chọn một bảng để xem Top 10 và chỉnh bảng hiển thị."
        ));
        inventory.setItem(10, item(Material.GOLD_INGOT,
                "§6§lTOP 10 TÀI SẢN ECO",
                "§7Xếp hạng theo số dư hiện tại trong Eco."));
        inventory.setItem(11, item(Material.CLOCK,
                "§b§lTOP 10 PLAYTIME ECO",
                "§7Thời gian chơi riêng của cụm Eco."));
        inventory.setItem(12, item(Material.DIAMOND_SWORD,
                "§c§lTOP 10 KILLS ECO",
                "§7Kills riêng của cụm Eco."));
        inventory.setItem(13, item(Material.EMERALD,
                "§a§lTOP 10 BÁN VẬT PHẨM ECO",
                "§7Tổng tiền nhận từ các giao dịch bán."));
        inventory.setItem(14, item(Material.CHEST,
                "§e§lTOP 10 CHI TIÊU SHOP ECO",
                "§7Tổng tiền mua hàng qua /shop."));
        inventory.setItem(19, item(Material.CLOCK,
                "§b§lTOP 10 PLAYTIME SURVIVAL",
                "§7Thời gian chơi riêng của cụm Survival."));
        inventory.setItem(20, item(Material.IRON_SWORD,
                "§c§lTOP 10 KILLS SURVIVAL",
                "§7Kills riêng của cụm Survival."));
        inventory.setItem(22, item(Material.CROSSBOW,
                "§6§lTOP 10 TEAM KILLS",
                "§7Tổng kills khi thành viên hạ người thuộc team khác."));
        inventory.setItem(23, item(Material.CAMPFIRE,
                "§d§lTOP 10 TEAM HOẠT ĐỘNG",
                "§7Tổng playtime của các thành viên hiện tại."));
        inventory.setItem(24, item(Material.PLAYER_HEAD,
                "§a§lTOP 10 TEAM THÀNH VIÊN",
                "§7Số thành viên hiện tại của mỗi team."));
        inventory.setItem(40, item(
                Material.COMPASS,
                "§b§lQUẢN LÝ NPC",
                "§7Mở menu thêm hoặc xóa NPC."
        ));
        inventory.setItem(42, item(
                Material.NAME_TAG,
                "§b§lQUẢN LÝ TEXT",
                "§7Mở menu thêm, sửa hoặc xóa Text."
        ));
        inventory.setItem(43, item(
                Material.ARROW,
                "§e§lQUAY LẠI",
                "§7Trở về nhóm NPC / Text / Top."
        ));
        player.openInventory(inventory);
        plugin.getSoundService().play(player, SoundCue.GUI_OPEN);
    }

    private void openBoard(Player player, Board board) {
        List<Entry> entries;
        Rank personalRank;

        try {
            entries = repository.top(board, 10);
            personalRank = repository.rank(
                    board,
                    player.getUniqueId()
            ).orElse(null);
        } catch (RuntimeException exception) {
            player.sendMessage(
                    "§cKhông thể tải bảng " + board.label() + "."
            );
            plugin.getLogger().warning(
                    "AdminTool leaderboard error for "
                            + board.key() + ": "
                            + exception.getMessage()
            );
            return;
        }

        ToolHolder holder = new ToolHolder(
                player.getUniqueId(),
                board
        );
        Inventory inventory = Bukkit.createInventory(
                holder,
                BOARD_SIZE,
                "§8" + board.label()
        );
        holder.bind(inventory);
        fill(inventory);

        inventory.setItem(4, item(
                Material.NETHER_STAR,
                "§6§l" + board.hologramTitle(),
                "§7Bảng công khai là chữ nổi 2D TextDisplay.",
                "§7Quản lý vị trí bảng ngay trong AdminTool.",
                "§7Hạng riêng chỉ hiển thị trong menu này."
        ));

        for (int index = 0; index < entries.size(); index++) {
            Entry entry = entries.get(index);
            ItemStack displayItem = board.isPlayerBoard()
                    ? createPlayerEntry(entry, index, board)
                    : createTeamEntry(entry, index, board);
            inventory.setItem(ENTRY_SLOTS[index], displayItem);
        }

        if (entries.isEmpty()) {
            inventory.setItem(13, item(
                    Material.BARRIER,
                    "§cChưa có dữ liệu",
                    "§7Chưa có người chơi hoặc team có giá trị trên bảng này."
            ));
        }

        inventory.setItem(
                31,
                createPersonalRankItem(player, board, personalRank)
        );
        inventory.setItem(45, item(
                Material.GLOWSTONE,
                "§a§lĐẶT / DI CHUYỂN CHỮ NỔI",
                "§7Đặt bảng Top 10 tại vị trí hiện tại của bạn.",
                "§7Bảng sẽ được lưu chung trong texts.yml."
        ));
        inventory.setItem(47, item(
                Material.BARRIER,
                "§c§lXÓA CHỮ NỔI",
                "§7Gỡ bảng Top 10 này khỏi thế giới."
        ));
        inventory.setItem(49, item(
                Material.ARROW,
                "§e§lQUAY LẠI",
                "§7Trở về danh sách các bảng Top."
        ));
        inventory.setItem(51, item(
                Material.BOOKSHELF,
                "§6§lCHỌN BẢNG TOP KHÁC",
                "§7Mở danh sách bảng Top 10."
        ));
        inventory.setItem(53, item(
                Material.CLOCK,
                "§b§lLÀM MỚI",
                "§7Tải lại Top 10 và hạng riêng của bạn."
        ));

        player.openInventory(inventory);
        plugin.getSoundService().play(player, SoundCue.GUI_OPEN);
    }

    private ItemStack createPlayerEntry(
            Entry entry,
            int index,
            Board board
    ) {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        ItemMeta raw = head.getItemMeta();

        if (raw instanceof SkullMeta meta) {
            try {
                meta.setOwningPlayer(
                        Bukkit.getOfflinePlayer(
                                UUID.fromString(entry.entryId())
                        )
                );
            } catch (IllegalArgumentException ignored) {
                // Use the default player head if a legacy UUID is malformed.
            }

            meta.setDisplayName(
                    "§e#" + (index + 1) + " §f" + entry.entryName()
            );
            meta.setLore(List.of(
                    "§7" + formatValue(board, entry.value())
            ));
            head.setItemMeta(meta);
        }

        return head;
    }

    private ItemStack createTeamEntry(
            Entry entry,
            int index,
            Board board
    ) {
        ItemStack banner = new ItemStack(Material.WHITE_BANNER);
        ItemMeta meta = banner.getItemMeta();

        if (meta != null) {
            meta.setDisplayName(
                    "§e#" + (index + 1) + " §f" + entry.entryName()
            );
            meta.setLore(List.of(
                    "§7" + formatValue(board, entry.value())
            ));
            banner.setItemMeta(meta);
        }

        return banner;
    }

    private ItemStack createPersonalRankItem(
            Player player,
            Board board,
            Rank rank
    ) {
        ItemStack item = new ItemStack(Material.PLAYER_HEAD);
        ItemMeta raw = item.getItemMeta();

        if (raw instanceof SkullMeta meta) {
            meta.setOwningPlayer(player);
            meta.setDisplayName("§b§lHẠNG RIÊNG CỦA BẠN");

            if (rank == null) {
                meta.setLore(List.of(
                        board.isTeamBoard()
                                ? "§7Bạn chưa thuộc team có dữ liệu trên bảng này."
                                : "§7Bạn chưa có dữ liệu trên bảng này."
                ));
            } else {
                meta.setLore(List.of(
                        board.isTeamBoard()
                                ? "§7Team: §f" + rank.entryName()
                                : "§7Người chơi: §f" + player.getName(),
                        "§7Xếp hạng: §e#" + rank.position(),
                        "§7Giá trị: §6"
                                + formatValue(board, rank.value())
                ));
            }

            item.setItemMeta(meta);
        }

        return item;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (top.getHolder() instanceof CategoryHolder categoryHolder) {
            event.setCancelled(true);
            if (!(event.getWhoClicked() instanceof Player player)
                    || !categoryHolder.viewerId().equals(player.getUniqueId())
                    || event.getClickedInventory() != top) {
                return;
            }
            if (!roles.isOwner(player)) {
                player.closeInventory();
                player.sendMessage("§cChỉ Owner mới được sử dụng AdminTool.");
                return;
            }
            plugin.getSoundService().play(player, SoundCue.GUI_CLICK);
            handleCategoryClick(player, categoryHolder.view(), event.getRawSlot());
            return;
        }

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
            Board selected = boardAtMainSlot(slot);
            if (selected != null) {
                openBoard(player, selected);
            } else if (slot == 40) {
                moreMenu.open(player);
            } else if (slot == 42) {
                textMenu.open(player, 0);
            } else if (slot == 43) {
                openManagementMenu(player);
            }
            return;
        }

        switch (slot) {
            case 45 -> setHologram(player, holder.board());
            case 47 -> removeHologram(player, holder.board());
            case 49, 51 -> openTopBoardsMenu(player);
            case 53 -> openBoard(player, holder.board());
            default -> {
            }
        }
    }

    private void handleCategoryClick(
            Player player,
            CategoryView view,
            int slot
    ) {
        switch (view) {
            case ROOT -> {
                if (slot == 11) {
                    openManagementMenu(player);
                } else if (slot == 15) {
                    openBuildingMenu(player);
                }
            }
            case MANAGEMENT -> {
                switch (slot) {
                    case 10 -> openTopBoardsMenu(player);
                    case 13 -> moreMenu.open(player);
                    case 16 -> textMenu.open(player, 0);
                    case 22 -> openMain(player);
                    default -> {
                    }
                }
            }
            case BUILDING -> {
                if (slot == 10) {
                    openBuildingTools(player);
                } else if (slot == 12) {
                    player.closeInventory();
                    player.performCommand("lockspawn");
                } else if (slot == 14 || slot == 16) {
                    AdminToolBuildingFeatureModule building =
                            plugin.getFeature(AdminToolBuildingFeatureModule.class);
                    if (building == null) {
                        player.sendMessage("§cHệ thống Building chưa sẵn sàng.");
                    } else {
                        building.setSpawnForAdminTool(
                                player,
                                slot == 14 ? ClusterId.ECO : ClusterId.SURVIVAL
                        );
                    }
                } else if (slot == 22) {
                    openMain(player);
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryDrag(InventoryDragEvent event) {
        InventoryHolder holder = event.getView().getTopInventory().getHolder();
        if (holder instanceof ToolHolder || holder instanceof CategoryHolder) {
            event.setCancelled(true);
        }
    }

    private void openBuildingTools(Player player) {
        player.closeInventory();
        // The existing command chooses Eco/Survival spawn from the player's active cluster.
        player.performCommand("unlockspawn");
    }

    private Board boardAtMainSlot(int slot) {
        return switch (slot) {
            case 10 -> Board.ECO_MONEY;
            case 11 -> Board.ECO_PLAYTIME;
            case 12 -> Board.ECO_KILLS;
            case 13 -> Board.SELL_REVENUE;
            case 14 -> Board.SHOP_SPENDING;
            case 19 -> Board.SURVIVAL_PLAYTIME;
            case 20 -> Board.SURVIVAL_KILLS;
            case 22 -> Board.TEAM_KILLS;
            case 23 -> Board.TEAM_ACTIVITY;
            case 24 -> Board.TEAM_SIZE;
            default -> null;
        };
    }

    private void setHologram(Player player, Board board) {
        Location location = player.getLocation()
                .clone()
                .add(0.0, 2.0, 0.0);

        try {
            textFeature.upsertManagedText(
                    board.key(),
                    location,
                    renderHologram(board)
            );
        } catch (RuntimeException exception) {
            plugin.getLogger().warning(
                    "Could not place AdminTool hologram "
                            + board.key() + ": "
                            + exception.getMessage()
            );
            player.sendMessage(
                    "§cKhông thể đặt chữ nổi: "
                            + safeMessage(exception)
            );
            return;
        }

        player.sendMessage(
                "§aĐã đặt/di chuyển chữ nổi 2D §f"
                        + board.label()
                        + " §atại vị trí của bạn."
        );
        plugin.getSoundService().play(player, SoundCue.SUCCESS);
        openBoard(player, board);
    }

    private void removeHologram(Player player, Board board) {
        boolean removed;

        try {
            removed = textFeature.removeManagedText(board.key());
        } catch (RuntimeException exception) {
            player.sendMessage(
                    "§cKhông thể xóa chữ nổi: "
                            + safeMessage(exception)
            );
            return;
        }

        player.sendMessage(
                removed
                        ? "§eĐã xóa chữ nổi " + board.label() + "."
                        : "§7Bảng " + board.label()
                                + " chưa được đặt trong thế giới."
        );
        plugin.getSoundService().play(player, SoundCue.SUCCESS);
        openBoard(player, board);
    }

    private void refreshHolograms() {
        if (plugin == null || repository == null || textFeature == null) {
            return;
        }

        for (Board board : Board.values()) {
            try {
                if (textFeature.getManagedTextLocation(board.key()).isPresent()) {
                    textFeature.updateManagedTextContent(
                            board.key(),
                            renderHologram(board)
                    );
                }
            } catch (RuntimeException exception) {
                plugin.getLogger().warning(
                        "Could not refresh AdminTool "
                                + board.key() + " hologram: "
                                + exception.getMessage()
                );
            }
        }
    }

    private String renderHologram(Board board) {
        StringBuilder text = new StringBuilder()
                .append("&6&l")
                .append(board.hologramTitle());

        List<Entry> entries = repository.top(board, 10);
        if (entries.isEmpty()) {
            return text.append("\n&7Chưa có dữ liệu.").toString();
        }

        for (int index = 0; index < entries.size(); index++) {
            Entry entry = entries.get(index);
            text.append('\n')
                    .append("&e#").append(index + 1)
                    .append(" &f").append(entry.entryName())
                    .append(" &8- &a")
                    .append(formatValue(board, entry.value()));
        }

        return text.toString();
    }

    private String formatValue(Board board, long value) {
        return switch (board.valueKind()) {
            case MONEY -> MoneyFormatter.format(
                    Money.of(Math.max(0L, value))
            );
            case TIME -> formatPlaytime(value);
            case NUMBER -> String.format(Locale.US, "%,d", value);
        };
    }

    private String formatPlaytime(long totalSeconds) {
        long seconds = Math.max(0L, totalSeconds);
        long days = seconds / 86_400L;
        long hours = (seconds % 86_400L) / 3_600L;
        long minutes = (seconds % 3_600L) / 60L;

        if (days > 0) {
            return days + "d " + hours + "h";
        }
        if (hours > 0) {
            return hours + "h " + minutes + "m";
        }
        return minutes + "m";
    }

    /** Imports old AdminTool locations into texts.yml and removes old entities. */
    private void migrateLegacyHolograms() {
        File legacyFile = new File(
                plugin.getDataFolder(),
                "admintool.yml"
        );
        if (!legacyFile.isFile()) {
            return;
        }

        YamlConfiguration legacy =
                YamlConfiguration.loadConfiguration(legacyFile);
        ConfigurationSection boards =
                legacy.getConfigurationSection("boards");

        if (boards == null) {
            return;
        }

        for (Map.Entry<String, String> mapping
                : LEGACY_BOARD_KEYS.entrySet()) {
            String legacyKey = mapping.getKey();
            String newKey = mapping.getValue();
            String path = "boards." + legacyKey + ".";
            String worldName = legacy.getString(path + "world", "");
            World world = Bukkit.getWorld(worldName);

            if (world == null) {
                continue;
            }

            Location oldLocation = new Location(
                    world,
                    legacy.getDouble(path + "x"),
                    legacy.getDouble(path + "y"),
                    legacy.getDouble(path + "z"),
                    (float) legacy.getDouble(path + "yaw"),
                    (float) legacy.getDouble(path + "pitch")
            );

            world.getChunkAt(
                    oldLocation.getBlockX() >> 4,
                    oldLocation.getBlockZ() >> 4
            ).load();

            if (textFeature.getManagedTextLocation(newKey).isEmpty()) {
                Board board = findBoard(newKey);
                if (board != null) {
                    textFeature.upsertManagedText(
                            newKey,
                            oldLocation,
                            renderHologram(board)
                    );
                }
            }
        }

        removeLegacyEntities();
    }

    private Board findBoard(String key) {
        for (Board board : Board.values()) {
            if (board.key().equals(key)) {
                return board;
            }
        }
        return null;
    }

    private void removeLegacyEntities() {
        for (World world : Bukkit.getWorlds()) {
            for (Entity entity :
                    new ArrayList<>(world.getEntities())) {
                if (!(entity instanceof TextDisplay display)) {
                    continue;
                }

                String stored =
                        display.getPersistentDataContainer().get(
                                legacyBoardKey,
                                PersistentDataType.STRING
                        );

                if (stored != null
                        && LEGACY_BOARD_KEYS.containsKey(stored)) {
                    display.remove();
                }
            }
        }
    }

    private ItemStack item(
            Material material,
            String name,
            String... lore
    ) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();

        if (meta != null) {
            meta.setDisplayName(name);
            meta.setLore(List.of(lore));
            item.setItemMeta(meta);
        }

        return item;
    }

    private void fill(Inventory inventory) {
        ItemStack filler = item(
                Material.BLACK_STAINED_GLASS_PANE,
                "§r"
        );

        for (int slot = 0; slot < inventory.getSize(); slot++) {
            inventory.setItem(slot, filler);
        }
    }

    private String safeMessage(RuntimeException exception) {
        String message = exception.getMessage();
        return message == null || message.isBlank()
                ? "Lỗi không xác định."
                : message;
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
        textFeature = null;
        moreMenu = null;
        textMenu = null;
        legacyBoardKey = null;
    }

    private enum CategoryView {
        ROOT,
        MANAGEMENT,
        BUILDING
    }

    private static final class CategoryHolder implements InventoryHolder {
        private final UUID viewerId;
        private final CategoryView view;
        private Inventory inventory;

        private CategoryHolder(UUID viewerId, CategoryView view) {
            this.viewerId = viewerId;
            this.view = view;
        }

        private void bind(Inventory inventory) {
            this.inventory = inventory;
        }

        private UUID viewerId() {
            return viewerId;
        }

        private CategoryView view() {
            return view;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static final class ToolHolder
            implements InventoryHolder {

        private final UUID viewerId;
        private final Board board;
        private Inventory inventory;

        private ToolHolder(UUID viewerId, Board board) {
            this.viewerId = viewerId;
            this.board = board;
        }

        private void bind(Inventory inventory) {
            this.inventory = inventory;
        }

        private UUID viewerId() {
            return viewerId;
        }

        private Board board() {
            return board;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }
}
