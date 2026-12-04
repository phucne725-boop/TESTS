package vn.phuc.pscore.home;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.role.RoleLimitService;
import vn.phuc.pscore.role.RoleService;
import vn.phuc.pscore.sound.SoundCue;
import vn.phuc.pscore.teleport.CombatTagListener;
import vn.phuc.pscore.teleport.TeleportListener;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class HomeMenuController
        implements PSCore.FeatureModule, Listener {

    private static final int[] HOME_SLOTS = {
            10, 12, 14, 16
    };

    private static final int CLOSE_SLOT = 22;
    private static final int DELETE_CONFIRM_SLOT = 2;
    private static final int DELETE_CANCEL_SLOT = 6;

    private final Map<UUID, String> pendingRename =
            new ConcurrentHashMap<>();

    private PSCore plugin;
    private HomeService homeService;

    @Override
    public void enable(PSCore plugin) {
        this.plugin = plugin;

        RoleLimitService limits = new RoleLimitService(
                plugin.requireFeature(RoleService.class)
        );

        homeService = new HomeService(
                new SqliteHomeRepository(
                        plugin.getDatabaseManager()
                ),
                limits
        );

        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    public HomeService getHomeService() {
        if (homeService == null) {
            throw new IllegalStateException(
                    "HomeMenuController has not been enabled."
            );
        }

        return homeService;
    }

    public void open(Player player) {
        List<HomeLocation> homes = homeService.getHomes(
                player.getUniqueId()
        );

        int limit = homeService.getHomeLimit(
                player.getUniqueId()
        );

        int displayCount = Math.min(
                limit,
                HOME_SLOTS.length
        );

        Map<Integer, String> displayedHomes = new HashMap<>();

        HomeMenuHolder holder = new HomeMenuHolder(
                player.getUniqueId(),
                displayedHomes
        );

        Inventory inventory = Bukkit.createInventory(
                holder,
                27,
                ChatColor.DARK_GRAY + "Nhà của bạn"
        );

        holder.setInventory(inventory);
        fill(inventory, Material.GRAY_STAINED_GLASS_PANE);

        inventory.setItem(
                4,
                createItem(
                        Material.BOOK,
                        "§e§lQuản lý nhà",
                        List.of(
                                "§7Giới hạn hiện tại: §f" + limit,
                                "§7Nhấn trái: dịch chuyển hoặc đặt nhà.",
                                "§7Nhấn phải: xóa nhà (có xác nhận).",
                                "§7Shift + trái: đổi tên nhà.",
                                "§8Tên nhà: chữ tiếng Anh, số, _ hoặc -"
                        )
                )
        );

        int slotIndex = 0;

        for (HomeLocation home : homes) {
            if (slotIndex >= displayCount) {
                break;
            }

            int slot = HOME_SLOTS[slotIndex++];

            displayedHomes.put(slot, home.homeKey());
            holder.setHomeKey(slot, home.homeKey());

            inventory.setItem(
                    slot,
                    createItem(
                            Material.RED_BED,
                            "§a§l" + home.homeKey(),
                            List.of(
                                    "§7Thế giới: §f" + home.worldName(),
                                    "§7Tọa độ: §f"
                                            + format(home.x()) + ", "
                                            + format(home.y()) + ", "
                                            + format(home.z()),
                                    "",
                                    "§eNhấn trái: dịch chuyển",
                                    "§cNhấn phải: yêu cầu xóa",
                                    "§bShift + trái: đổi tên"
                            )
                    )
            );
        }

        while (slotIndex < displayCount) {
            int slot = HOME_SLOTS[slotIndex++];

            inventory.setItem(
                    slot,
                    createItem(
                            Material.WHITE_BED,
                            "§a§lĐặt nhà mới",
                            List.of(
                                    "§7Lưu vị trí hiện tại của bạn.",
                                    "§7Tên mặc định: home1, home2...",
                                    "",
                                    "§eNhấn trái để đặt nhà."
                            )
                    )
            );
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
        plugin.getSoundService().play(player, SoundCue.GUI_OPEN);
    }

    public void openDeleteConfirmation(
            Player player,
            String homeKey
    ) {
        String key = homeService.validateKey(homeKey);

        if (homeService.find(
                player.getUniqueId(),
                key
        ).isEmpty()) {
            player.sendMessage("§cKhông tìm thấy nhà " + key + ".");
            plugin.getSoundService().play(
                    player,
                    SoundCue.FAILURE
            );
            return;
        }

        HomeMenuHolder holder = new HomeMenuHolder(
                player.getUniqueId(),
                key
        );

        Inventory inventory = Bukkit.createInventory(
                holder,
                9,
                "§4Xác nhận xóa nhà"
        );

        holder.setInventory(inventory);
        fill(inventory, Material.GRAY_STAINED_GLASS_PANE);

        inventory.setItem(
                DELETE_CONFIRM_SLOT,
                createItem(
                        Material.RED_CONCRETE,
                        "§c§lXác nhận xóa",
                        List.of("§7Xóa vĩnh viễn nhà: §f" + key)
                )
        );

        inventory.setItem(
                DELETE_CANCEL_SLOT,
                createItem(
                        Material.LIME_CONCRETE,
                        "§a§lKhông xóa",
                        List.of("§7Quay lại menu nhà.")
                )
        );

        player.openInventory(inventory);
        plugin.getSoundService().play(
                player,
                SoundCue.GUI_OPEN
        );
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder()
                instanceof HomeMenuHolder holder)) {
            return;
        }

        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)
                || !holder.getOwnerId().equals(
                        player.getUniqueId()
                )) {
            return;
        }

        int slot = event.getRawSlot();

        if (slot < 0
                || slot >= event.getView()
                        .getTopInventory()
                        .getSize()) {
            return;
        }

        plugin.getSoundService().play(
                player,
                SoundCue.GUI_CLICK
        );

        if (holder.isDeleteConfirmation()) {
            handleDeleteConfirmation(
                    player,
                    holder,
                    slot
            );
            return;
        }

        if (slot == CLOSE_SLOT) {
            player.closeInventory();
            return;
        }

        if (!isHomeSlot(slot)) {
            return;
        }

        String existingKey = holder.getHomeKey(slot);

        if (existingKey == null) {
            if (event.isLeftClick()) {
                createHomeFromMenu(player);
            }
            return;
        }

        if (event.isShiftClick() && event.isLeftClick()) {
            pendingRename.put(
                    player.getUniqueId(),
                    existingKey
            );

            player.closeInventory();

            player.sendMessage(
                    "§eNhập tên mới cho nhà §f"
                            + existingKey
                            + "§e trong chat. Nhập §fcancel §eđể hủy."
            );
            return;
        }

        if (event.isRightClick()) {
            openDeleteConfirmation(player, existingKey);
            return;
        }

        if (event.isLeftClick()) {
            teleportHome(player, existingKey);
        }
    }

    private void handleDeleteConfirmation(
            Player player,
            HomeMenuHolder holder,
            int slot
    ) {
        if (slot == DELETE_CANCEL_SLOT) {
            open(player);
            return;
        }

        if (slot != DELETE_CONFIRM_SLOT) {
            return;
        }

        boolean deleted = homeService.deleteHome(
                player.getUniqueId(),
                holder.getDeleteKey()
        );

        if (deleted) {
            player.sendMessage(
                    "§aĐã xóa nhà §f"
                            + holder.getDeleteKey()
                            + "§a."
            );
            plugin.getSoundService().play(
                    player,
                    SoundCue.SUCCESS
            );
        } else {
            player.sendMessage("§cNhà này không còn tồn tại.");
            plugin.getSoundService().play(
                    player,
                    SoundCue.FAILURE
            );
        }

        open(player);
    }

    private void createHomeFromMenu(Player player) {
        int limit = homeService.getHomeLimit(
                player.getUniqueId()
        );

        if (homeService.getHomes(
                player.getUniqueId()
        ).size() >= limit) {
            player.sendMessage(
                    "§cBạn đã đạt giới hạn " + limit + " nhà."
            );
            plugin.getSoundService().play(
                    player,
                    SoundCue.FAILURE
            );
            return;
        }

        String key = firstAvailableDefaultName(
                player.getUniqueId()
        );

        if (key == null) {
            player.sendMessage(
                    "§cKhông tìm được tên nhà mặc định. "
                            + "Hãy dùng /sethome <tên>."
            );
            plugin.getSoundService().play(
                    player,
                    SoundCue.FAILURE
            );
            return;
        }

        try {
            homeService.setHome(
                    player.getUniqueId(),
                    key,
                    player.getLocation()
            );

            player.sendMessage(
                    "§aĐã đặt nhà §f" + key + "§a."
            );

            plugin.getSoundService().play(
                    player,
                    SoundCue.SUCCESS
            );

            open(player);

        } catch (RuntimeException exception) {
            player.sendMessage(
                    "§cKhông thể đặt nhà: "
                            + exception.getMessage()
            );
            plugin.getSoundService().play(
                    player,
                    SoundCue.FAILURE
            );
        }
    }

    private String firstAvailableDefaultName(UUID playerId) {
        for (int number = 1; number <= 4; number++) {
            String candidate = "home" + number;

            if (homeService.find(
                    playerId,
                    candidate
            ).isEmpty()) {
                return candidate;
            }
        }

        return null;
    }

    private void teleportHome(
            Player player,
            String homeKey
    ) {
        CombatTagListener combat = plugin.getFeature(
                CombatTagListener.class
        );

        if (combat != null
                && combat.getCombatTagService().isTagged(
                        player.getUniqueId()
                )) {
            player.sendMessage(
                    "§cBạn không thể về nhà khi đang trong combat."
            );
            plugin.getSoundService().play(
                    player,
                    SoundCue.FAILURE
            );
            return;
        }

        Optional<HomeLocation> selected = homeService.find(
                player.getUniqueId(),
                homeKey
        );

        if (selected.isEmpty()) {
            player.sendMessage(
                    "§cKhông tìm thấy nhà " + homeKey + "."
            );
            plugin.getSoundService().play(
                    player,
                    SoundCue.FAILURE
            );
            open(player);
            return;
        }

        HomeLocation home = selected.get();
        World world = Bukkit.getWorld(home.worldId());

        if (world == null) {
            world = Bukkit.getWorld(home.worldName());
        }

        if (world == null) {
            player.sendMessage(
                    "§cThế giới chứa nhà này hiện không tồn tại "
                            + "hoặc chưa được tải."
            );
            plugin.getSoundService().play(
                    player,
                    SoundCue.FAILURE
            );
            return;
        }

        TeleportListener teleport = plugin.getFeature(
                TeleportListener.class
        );

        if (teleport == null) {
            player.sendMessage(
                    "§cHệ thống dịch chuyển hiện chưa sẵn sàng."
            );
            plugin.getSoundService().play(
                    player,
                    SoundCue.FAILURE
            );
            return;
        }

        boolean started = teleport.getCountdownService().start(
                player,
                home.toLocation(world),
                "nhà " + home.homeKey()
        );

        if (started) {
            player.closeInventory();
        }
    }

    @EventHandler
    public void onRenameChat(AsyncPlayerChatEvent event) {
        UUID playerId = event.getPlayer().getUniqueId();
        String oldName = pendingRename.remove(playerId);

        if (oldName == null) {
            return;
        }

        event.setCancelled(true);

        String requestedName = event.getMessage().trim();
        Player player = event.getPlayer();

        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }

            if (requestedName.equalsIgnoreCase("cancel")) {
                player.sendMessage("§eĐã hủy đổi tên nhà.");
                return;
            }

            try {
                boolean renamed = homeService.renameHome(
                        playerId,
                        oldName,
                        requestedName
                );

                if (renamed) {
                    player.sendMessage(
                            "§aĐã đổi tên nhà thành §f"
                                    + homeService.validateKey(
                                            requestedName
                                    )
                                    + "§a."
                    );

                    plugin.getSoundService().play(
                            player,
                            SoundCue.SUCCESS
                    );
                } else {
                    player.sendMessage(
                            "§cKhông tìm thấy nhà cũ để đổi tên."
                    );

                    plugin.getSoundService().play(
                            player,
                            SoundCue.FAILURE
                    );
                }

                open(player);

            } catch (RuntimeException exception) {
                player.sendMessage(
                        "§cKhông thể đổi tên: "
                                + exception.getMessage()
                );

                plugin.getSoundService().play(
                        player,
                        SoundCue.FAILURE
                );

                open(player);
            }
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        pendingRename.remove(
                event.getPlayer().getUniqueId()
        );
    }

    private boolean isHomeSlot(int slot) {
        for (int homeSlot : HOME_SLOTS) {
            if (homeSlot == slot) {
                return true;
            }
        }

        return false;
    }

    private void fill(
            Inventory inventory,
            Material material
    ) {
        ItemStack filler = createItem(
                material,
                " ",
                List.of()
        );

        for (int slot = 0; slot < inventory.getSize(); slot++) {
            inventory.setItem(slot, filler);
        }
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

    @Override
    public void disable() {
        pendingRename.clear();
        homeService = null;
        plugin = null;
    }
                    }
