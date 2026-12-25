
package vn.phuc.pscore.settings;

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
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.role.RoleDisplayService;
import vn.phuc.pscore.sound.SoundCue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

public final class SettingsMenuController
        implements PSCore.FeatureModule, Listener, CommandExecutor {

    private static final int EGG_PAGE_SIZE = 45;

    private PSCore plugin;
    private SettingsService settingsService;

    @Override
    public void enable(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");

        settingsService = new SettingsService(
                new PlayerSettingsRepository(plugin.getDatabaseManager())
        );

        SettingsAccess.bind(settingsService);

        int radius = Math.max(
                8,
                Math.min(
                        256,
                        plugin.getConfig().getInt(
                                "settings.mob-spawn-radius",
                                64
                        )
                )
        );

        Bukkit.getPluginManager().registerEvents(this, plugin);

        Bukkit.getPluginManager().registerEvents(
                new MobSpawnSettingsListener(
                        plugin,
                        settingsService,
                        radius
                ),
                plugin
        );

        registerCommand("setting");
        registerCommand("nv");

        for (Player player : Bukkit.getOnlinePlayers()) {
            applyNightVision(
                    player,
                    settingsService.isNightVisionEnabled(
                            player.getUniqueId()
                    )
            );
        }

        plugin.getLogger().info(
                "Player settings and Mob Spawn system enabled. "
                        + "Mob spawn radius: " + radius
        );
    }

    public SettingsService getSettingsService() {
        if (settingsService == null) {
            throw new IllegalStateException(
                    "SettingsMenuController has not been enabled."
            );
        }

        return settingsService;
    }

    private void registerCommand(String name) {
        PluginCommand command = plugin.getCommand(name);

        if (command == null) {
            throw new IllegalStateException(
                    "Command '" + name + "' is missing from plugin.yml."
            );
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
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Lệnh này chỉ dành cho người chơi.");
            return true;
        }

        String commandName = command.getName().toLowerCase(Locale.ROOT);

        if (args.length != 0) {
            player.sendMessage(
                    commandName.equals("setting")
                            ? "§eSử dụng: /setting"
                            : "§eSử dụng: /nv"
            );
            return true;
        }

        try {
            if (commandName.equals("setting")) {
                plugin.getSoundService().play(
                        player,
                        SoundCue.GUI_OPEN
                );
                openMain(player);
                return true;
            }

            if (commandName.equals("nv")) {
                toggleNightVision(player);
                return true;
            }

            player.sendMessage("§cKhông nhận diện được lệnh.");

        } catch (RuntimeException exception) {
            plugin.getLogger().warning(
                    "Could not update settings for " + player.getName()
                            + ": " + exception.getMessage()
            );

            player.sendMessage(
                    "§cKhông thể lưu cài đặt. Vui lòng thử lại."
            );
        }

        return true;
    }

    private void toggleNightVision(Player player) {
        UUID playerId = player.getUniqueId();
        boolean enabled = !settingsService.isNightVisionEnabled(playerId);

        settingsService.setNightVision(playerId, enabled);
        applyNightVision(player, enabled);

        player.sendMessage(
                enabled
                        ? "§aĐã bật Night Vision."
                        : "§eĐã tắt Night Vision."
        );
    }

    public void openMain(Player player) {
        PlayerSettings settings =
                settingsService.get(player.getUniqueId());

        SettingsMenuHolder holder = new SettingsMenuHolder(
                player.getUniqueId(),
                SettingsMenuHolder.Screen.MAIN
        );

        Inventory inventory = Bukkit.createInventory(
                holder,
                45,
                "§8PS-Smp §7» §bCài đặt"
        );

        holder.bind(inventory);
        fillMainFrame(inventory);

        put(
                inventory,
                10,
                item(
                        Material.SPAWNER,
                        statusName(
                                "All Mob Spawn",
                                settings.mobSpawningEnabled()
                        ),
                        "§7Điều khiển sinh tự nhiên của TẤT CẢ mob.",
                        "§7Bao gồm gà, bò, cừu và quái vật.",
                        "§cTắt: chặn toàn bộ mob sinh tự nhiên.",
                        "§7Spawn Egg được cài riêng bên dưới.",
                        "§eNhấn để đổi trạng thái."
                )
        );

        put(
                inventory,
                11,
                item(
                        Material.ZOMBIE_HEAD,
                        statusName(
                                "Monster",
                                settings.monsterSpawningEnabled()
                        ),
                        "§7Điều khiển riêng quái thù địch sinh tự nhiên.",
                        "§7Ví dụ: Zombie, Skeleton, Creeper...",
                        "§7Chỉ có tác dụng khi All Mob Spawn đang bật.",
                        "§eNhấn để đổi trạng thái."
                )
        );

        put(
                inventory,
                12,
                item(
                        Material.EMERALD,
                        statusName(
                                "Quick Buy AH",
                                settings.quickBuyEnabled()
                        ),
                        "§7Bật/tắt mua nhanh trong Auction House.",
                        "§7Chỉ áp dụng cho tính năng mua nhanh trong AH.",
                        "§eNhấn để đổi trạng thái."
                )
        );

        put(
                inventory,
                14,
                item(
                        Material.OAK_SIGN,
                        statusName(
                                "Scoreboard",
                                settings.scoreboardEnabled()
                        ),
                        "§7Tắt sẽ ẩn bảng điểm cá nhân.",
                        "§eNhấn để đổi trạng thái."
                )
        );

        put(
                inventory,
                16,
                item(
                        Material.GLOWSTONE_DUST,
                        statusName(
                                "Night Vision",
                                settings.nightVisionEnabled()
                        ),
                        "§7Bật hoặc tắt hiệu ứng nhìn đêm.",
                        "§7Có thể dùng /nv để đổi nhanh.",
                        "§eNhấn để đổi trạng thái."
                )
        );

        put(
                inventory,
                20,
                item(
                        Material.NOTE_BLOCK,
                        statusName(
                                "Âm thanh",
                                plugin.getSoundService().isPlayerEnabled(player)
                        ),
                        "§7Bật hoặc tắt âm thanh cá nhân.",
                        "§7Lựa chọn được lưu trong dữ liệu người chơi.",
                        "§8Máy chủ vẫn có thể tắt âm thanh chung.",
                        "§eNhấn để đổi trạng thái."
                )
        );

        put(
                inventory,
                21,
                item(
                        Material.CHEST,
                        statusName(
                                "Thông báo giao Order",
                                plugin.getSoundService().isOrderNotificationsEnabled(player)
                        ),
                        "§7Nhận tin nhắn và âm thanh khi có người giao hàng",
                        "§7cho đơn mua do bạn tạo.",
                        "§eNhấn để bật/tắt."
                )
        );

        put(
                inventory,
                22,
                item(
                        Material.ZOMBIE_SPAWN_EGG,
                        "§bCài đặt Spawn Egg",
                        "§7Chọn từng loại trứng sinh mob.",
                        "§7Bao gồm tất cả Material Spawn Egg có trong server.",
                        "§7Độc lập với All Mob Spawn và Monster.",
                        "§eNhấn để mở."
                )
        );

        put(
                inventory,
                23,
                item(
                        Material.ENDER_PEARL,
                        statusName("TPAuto", settings.tpAutoEnabled()),
                        "§7Chỉ tự động chấp nhận yêu cầu /tpa gửi đến bạn.",
                        "§7Không tự động chấp nhận /tpahere hoặc /tphere.",
                        "§eNhấn để đổi trạng thái."
                )
        );

        put(
                inventory,
                24,
                item(
                        Material.COMPASS,
                        statusName(
                                "Nhận TPA",
                                settings.receiveTpaRequests()
                        ),
                        "§7Cho phép người khác gửi /tpa đến bạn.",
                        "§7Tắt chỉ chặn yêu cầu đến, bạn vẫn gửi được.",
                        "§eNhấn để đổi trạng thái."
                )
        );

        put(
                inventory,
                25,
                item(
                        Material.ENDER_EYE,
                        statusName(
                                "Nhận TPAHere",
                                settings.receiveTpahereRequests()
                        ),
                        "§7Cho phép người khác mời bạn đến chỗ họ.",
                        "§7Tắt chỉ chặn lời mời đến, không phải /block.",
                        "§eNhấn để đổi trạng thái."
                )
        );

        put(
                inventory,
                26,
                item(
                        Material.NAME_TAG,
                        statusName("Hiển thị Team Tag", settings.teamTagVisible()),
                        "§7Bật/tắt tag [Team] cạnh tên của bạn.",
                        "§7Áp dụng cho chat, tab và Discord relay.",
                        "§7Cài đặt riêng cho cụm hiện tại.",
                        "§eNhấn để đổi trạng thái."
                )
        );

        put(
                inventory,
                40,
                item(
                        Material.BARRIER,
                        "§cĐóng",
                        "§7Đóng menu cài đặt."
                )
        );

        player.openInventory(inventory);
    }

    private void fillMainFrame(Inventory inventory) {
        ItemStack frame = item(
                Material.GRAY_STAINED_GLASS_PANE,
                " ",
                ""
        );

        for (int slot = 0; slot < 9; slot++) {
            inventory.setItem(slot, frame.clone());
            inventory.setItem(36 + slot, frame.clone());
        }

        inventory.setItem(
                4,
                item(
                        Material.WRITABLE_BOOK,
                        "§b§lCÀI ĐẶT CÁ NHÂN",
                        "§7Tùy chỉnh trải nghiệm PS-Smp.",
                        "§8Các thay đổi được lưu tự động."
                )
        );

        inventory.setItem(
                40,
                item(
                        Material.BARRIER,
                        "§cĐóng",
                        "§7Đóng menu cài đặt."
                )
        );
    }

    private void openSpawnEggs(Player player, int requestedPage) {
        List<Material> eggs = getSpawnEggMaterials();

        int maxPage = Math.max(
                0,
                (eggs.size() - 1) / EGG_PAGE_SIZE
        );

        int page = Math.max(
                0,
                Math.min(requestedPage, maxPage)
        );

        PlayerSettings settings =
                settingsService.get(player.getUniqueId());

        SettingsMenuHolder holder = new SettingsMenuHolder(
                player.getUniqueId(),
                SettingsMenuHolder.Screen.SPAWN_EGGS
        );

        holder.page(page);

        Inventory inventory = Bukkit.createInventory(
                holder,
                54,
                "§8Spawn Egg §7(" + (page + 1) + "/" + (maxPage + 1) + ")"
        );

        holder.bind(inventory);

        int start = page * EGG_PAGE_SIZE;
        int end = Math.min(eggs.size(), start + EGG_PAGE_SIZE);

        for (int index = start; index < end; index++) {
            Material material = eggs.get(index);
            int slot = index - start;
            boolean disabled =
                    settings.isSpawnEggDisabled(material.name());

            holder.eggSlot(slot, material);

            inventory.setItem(
                    slot,
                    item(
                            material,
                            "§f" + formatMaterialName(material),
                            "§7Trạng thái: "
                                    + (disabled
                                    ? "§cĐã chặn"
                                    : "§aĐược phép"),
                            "§eNhấn để đổi trạng thái."
                    )
            );
        }

        inventory.setItem(
                45,
                item(
                        Material.ARROW,
                        "§eTrang trước",
                        "§7Quay lại trang trước."
                )
        );

        inventory.setItem(
                48,
                item(
                        Material.ARROW,
                        "§eVề cài đặt",
                        "§7Trở lại menu chính."
                )
        );

        inventory.setItem(
                50,
                item(
                        Material.BARRIER,
                        "§cĐóng",
                        "§7Đóng menu."
                )
        );

        inventory.setItem(
                53,
                item(
                        Material.ARROW,
                        "§eTrang sau",
                        "§7Mở trang tiếp theo."
                )
        );

        player.openInventory(inventory);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory()
                .getHolder() instanceof SettingsMenuHolder holder)) {
            return;
        }

        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }

        if (!holder.playerId().equals(player.getUniqueId())) {
            return;
        }

        if (event.getClickedInventory()
                != event.getView().getTopInventory()) {
            return;
        }

        plugin.getSoundService().play(player, SoundCue.GUI_CLICK);

        try {
            if (holder.screen() == SettingsMenuHolder.Screen.MAIN) {
                handleMainClick(player, event.getRawSlot());
            } else {
                handleEggClick(player, holder, event.getRawSlot());
            }

        } catch (RuntimeException exception) {
            plugin.getLogger().warning(
                    "Settings menu action failed for " + player.getName()
                            + ": " + exception.getMessage()
            );

            player.sendMessage("§cKhông thể thay đổi cài đặt.");
        }
    }

    private void handleMainClick(Player player, int slot) {
        UUID playerId = player.getUniqueId();

        switch (slot) {
            case 10 -> {
                boolean enabled =
                        settingsService.toggleMobSpawning(playerId);

                player.sendMessage(
                        enabled
                                ? "§aĐã bật All Mob Spawn."
                                : "§cĐã tắt All Mob Spawn: không mob nào sinh tự nhiên."
                );

                openMain(player);
            }

            case 11 -> {
                boolean enabled =
                        settingsService.toggleMonsterSpawning(playerId);

                player.sendMessage(
                        enabled
                                ? "§aĐã bật sinh quái vật thù địch."
                                : "§eĐã tắt sinh quái vật thù địch."
                );

                openMain(player);
            }

            case 12 -> {
                boolean enabled =
                        settingsService.toggleQuickBuy(playerId);

                player.sendMessage(
                        enabled
                                ? "§aĐã bật Quick Buy AH."
                                : "§eĐã tắt Quick Buy AH."
                );

                openMain(player);
            }

            case 14 -> {
                boolean enabled =
                        settingsService.toggleScoreboard(playerId);

                player.sendMessage(
                        enabled
                                ? "§aĐã bật Scoreboard."
                                : "§eĐã ẩn Scoreboard cá nhân."
                );

                openMain(player);
            }

            case 16 -> {
                boolean enabled =
                        !settingsService.isNightVisionEnabled(playerId);

                settingsService.setNightVision(playerId, enabled);
                applyNightVision(player, enabled);

                player.sendMessage(
                        enabled
                                ? "§aĐã bật Night Vision."
                                : "§eĐã tắt Night Vision."
                );

                openMain(player);
            }

            case 20 -> {
                boolean enabled =
                        !plugin.getSoundService().isPlayerEnabled(player);

                plugin.getSoundService().setPlayerEnabled(
                        player,
                        enabled
                );

                player.sendMessage(
                        enabled
                                ? "§aĐã bật âm thanh cá nhân."
                                : "§eĐã tắt âm thanh cá nhân."
                );

                if (enabled) {
                    plugin.getSoundService().play(
                            player,
                            SoundCue.SUCCESS
                    );
                }

                openMain(player);
            }

            case 21 -> {
                boolean enabled =
                        plugin.getSoundService().toggleOrderNotifications(player);
                player.sendMessage(
                        enabled
                                ? "§aĐã bật thông báo giao Order."
                                : "§eĐã tắt thông báo giao Order."
                );
                openMain(player);
            }

            case 22 -> openSpawnEggs(player, 0);

            case 23 -> {
                boolean enabled =
                        settingsService.toggleTpAutoEnabled(playerId);

                player.sendMessage(
                        enabled
                                ? "§aĐã bật tự động chấp nhận TPA gửi đến bạn."
                                : "§eĐã tắt tự động chấp nhận TPA gửi đến bạn."
                );

                openMain(player);
            }

            case 24 -> {
                boolean enabled =
                        settingsService.toggleReceiveTpaRequests(playerId);

                player.sendMessage(
                        enabled
                                ? "§aĐã bật nhận yêu cầu TPA."
                                : "§eĐã tắt nhận yêu cầu TPA."
                );

                openMain(player);
            }

            case 25 -> {
                boolean enabled =
                        settingsService.toggleReceiveTpahereRequests(playerId);

                player.sendMessage(
                        enabled
                                ? "§aĐã bật nhận lời mời TPAHere."
                                : "§eĐã tắt nhận lời mời TPAHere."
                );

                openMain(player);
            }

            case 26 -> {
                boolean visible = settingsService.toggleTeamTagVisible(playerId);

                plugin.requireFeature(RoleDisplayService.class)
                        .refreshPlayer(player);

                player.sendMessage(
                        visible
                                ? "§aĐã bật hiển thị Team Tag trong cụm này."
                                : "§eĐã tắt hiển thị Team Tag trong cụm này."
                );

                openMain(player);
            }

            case 40 -> player.closeInventory();

            default -> {
            }
        }
    }

    private void handleEggClick(
            Player player,
            SettingsMenuHolder holder,
            int slot
    ) {
        if (slot >= 0 && slot < EGG_PAGE_SIZE) {
            Material material = holder.eggAt(slot);

            if (material == null) {
                return;
            }

            boolean allowed = settingsService.toggleSpawnEgg(
                    player.getUniqueId(),
                    material.name()
            );

            player.sendMessage(
                    allowed
                            ? "§aĐã cho phép "
                                    + formatMaterialName(material) + "."
                            : "§cĐã chặn "
                                    + formatMaterialName(material) + "."
            );

            openSpawnEggs(player, holder.page());
            return;
        }

        switch (slot) {
            case 45 -> openSpawnEggs(player, holder.page() - 1);
            case 48 -> openMain(player);
            case 50 -> player.closeInventory();
            case 53 -> openSpawnEggs(player, holder.page() + 1);
            default -> {
            }
        }
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory()
                .getHolder() instanceof SettingsMenuHolder) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (settingsService == null) {
            return;
        }

        Player player = event.getPlayer();

        try {
            applyNightVision(
                    player,
                    settingsService.isNightVisionEnabled(
                            player.getUniqueId()
                    )
            );

        } catch (RuntimeException exception) {
            plugin.getLogger().warning(
                    "Could not load settings for " + player.getName()
                            + ": " + exception.getMessage()
            );
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        if (settingsService != null) {
            settingsService.unload(
                    event.getPlayer().getUniqueId()
            );
        }
    }

    private void applyNightVision(Player player, boolean enabled) {
        if (enabled) {
            player.addPotionEffect(
                    new PotionEffect(
                            PotionEffectType.NIGHT_VISION,
                            Integer.MAX_VALUE,
                            0,
                            true,
                            false,
                            false
                    )
            );
        } else {
            player.removePotionEffect(PotionEffectType.NIGHT_VISION);
        }
    }

    private List<Material> getSpawnEggMaterials() {
        List<Material> eggs = new ArrayList<>();

        for (Material material : Material.values()) {
            if (material.name().endsWith("_SPAWN_EGG")) {
                eggs.add(material);
            }
        }

        eggs.sort(Comparator.comparing(Material::name));
        return List.copyOf(eggs);
    }

    private String statusName(String name, boolean enabled) {
        return name + ": " + (enabled ? "§aBẬT" : "§cTẮT");
    }

    private String formatMaterialName(Material material) {
        String value = material.name();

        if (value.endsWith("_SPAWN_EGG")) {
            value = value.substring(
                    0,
                    value.length() - "_SPAWN_EGG".length()
            );
        }

        return value.replace('_', ' ');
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
            meta.setLore(Arrays.asList(lore));
            item.setItemMeta(meta);
        }

        return item;
    }

    private void put(
            Inventory inventory,
            int slot,
            ItemStack item
    ) {
        inventory.setItem(slot, item);
    }

    @Override
    public void disable() {
        if (settingsService != null) {
            SettingsAccess.unbind(settingsService);
            settingsService.clear();
            settingsService = null;
        }

        plugin = null;
    }
}
