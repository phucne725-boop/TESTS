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
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import vn.phuc.pscore.PSCore;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public final class SettingsMenuController
        implements PSCore.FeatureModule, Listener, CommandExecutor {

    private static final int EGG_PAGE_SIZE = 45;

    private PSCore plugin;
    private SettingsService settingsService;

    public SettingsMenuController() {
    }

    @Override
    public void enable(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin);

        settingsService = new SettingsService(
                new PlayerSettingsRepository(
                        plugin.getDatabaseManager()
                )
        );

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
                        settingsService,
                        radius
                ),
                plugin
        );

        registerCommand("setting");
        registerCommand("nv");
        registerCommand("mv");

        for (Player player : Bukkit.getOnlinePlayers()) {
            applyNightVision(
                    player,
                    settingsService.isNightVisionEnabled(
                            player.getUniqueId()
                    )
            );
        }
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
                    "Command '" + name
                            + "' is missing from plugin.yml."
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
            sender.sendMessage(
                    "Lệnh này chỉ dành cho người chơi."
            );
            return true;
        }

        String commandName = command.getName().toLowerCase();

        if (args.length != 0) {
            player.sendMessage(
                    switch (commandName) {
                        case "setting" -> "§eSử dụng: /setting";
                        case "nv" -> "§eSử dụng: /nv";
                        case "mv" -> "§eSử dụng: /mv";
                        default -> "§eLệnh không hợp lệ.";
                    }
            );
            return true;
        }

        try {
            switch (commandName) {
                case "setting" -> openMain(player);

                case "nv" -> {
                    settingsService.setNightVision(
                            player.getUniqueId(),
                            true
                    );
                    applyNightVision(player, true);
                    player.sendMessage("§aĐã bật Night Vision.");
                }

                case "mv" -> {
                    settingsService.setNightVision(
                            player.getUniqueId(),
                            false
                    );
                    applyNightVision(player, false);
                    player.sendMessage("§eĐã tắt Night Vision.");
                }

                default -> player.sendMessage(
                        "§cKhông nhận diện được lệnh."
                );
            }

        } catch (RuntimeException exception) {
            plugin.getLogger().warning(
                    "Could not update settings for "
                            + player.getName()
                            + ": "
                            + exception.getMessage()
            );

            player.sendMessage(
                    "§cKhông thể lưu cài đặt. Vui lòng thử lại."
            );
        }

        return true;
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
                27,
                "§8Cài đặt PS-Smp"
        );

        holder.bind(inventory);

        put(
                inventory,
                10,
                item(
                        Material.SPAWNER,
                        statusName(
                                "Sinh mob",
                                settings.mobSpawningEnabled()
                        ),
                        "§7Bật hoặc tắt sinh mob trong khu vực.",
                        "§7Khi tắt, mob tự nhiên chỉ bị chặn",
                        "§7nếu không có người gần đó bật.",
                        "§eNhấn để đổi trạng thái."
                )
        );

        put(
                inventory,
                12,
                item(
                        Material.EMERALD,
                        statusName(
                                "Quick Buy",
                                settings.quickBuyEnabled()
                        ),
                        "§7Bật hoặc tắt chế độ mua nhanh.",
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
                        "§7Tắt sẽ chỉ hiển thị IP máy chủ.",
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
                        "§eNhấn để đổi trạng thái."
                )
        );

        put(
                inventory,
                22,
                item(
                        Material.ZOMBIE_SPAWN_EGG,
                        "§bCài đặt Spawn Egg",
                        "§7Chọn từng loại trứng sinh mob.",
                        "§7Có cả Villager Spawn Egg.",
                        "§eNhấn để mở."
                )
        );

        put(
                inventory,
                26,
                item(
                        Material.BARRIER,
                        "§cĐóng",
                        "§7Đóng menu cài đặt."
                )
        );

        player.openInventory(inventory);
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
                "§8Spawn Egg §7(" + (page + 1)
                        + "/" + (maxPage + 1) + ")"
        );

        holder.bind(inventory);

        int start = page * EGG_PAGE_SIZE;
        int end = Math.min(
                eggs.size(),
                start + EGG_PAGE_SIZE
        );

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

        try {
            if (holder.screen() == SettingsMenuHolder.Screen.MAIN) {
                handleMainClick(player, event.getRawSlot());
            } else {
                handleEggClick(
                        player,
                        holder,
                        event.getRawSlot()
                );
            }

        } catch (RuntimeException exception) {
            plugin.getLogger().warning(
                    "Settings menu action failed for "
                            + player.getName()
                            + ": "
                            + exception.getMessage()
            );

            player.sendMessage(
                    "§cKhông thể thay đổi cài đặt."
            );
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
                                ? "§aĐã bật sinh mob."
                                : "§cĐã tắt sinh mob."
                );

                openMain(player);
            }

            case 12 -> {
                boolean enabled =
                        settingsService.toggleQuickBuy(playerId);

                player.sendMessage(
                        enabled
                                ? "§aĐã bật Quick Buy."
                                : "§eĐã tắt Quick Buy."
                );

                openMain(player);
            }

            case 14 -> {
                boolean enabled =
                        settingsService.toggleScoreboard(playerId);

                player.sendMessage(
                        enabled
                                ? "§aĐã bật Scoreboard."
                                : "§eScoreboard sẽ chỉ hiển thị IP máy chủ."
                );

                openMain(player);
            }

            case 16 -> {
                boolean enabled =
                        !settingsService.isNightVisionEnabled(playerId);

                settingsService.setNightVision(
                        playerId,
                        enabled
                );
                applyNightVision(player, enabled);

                player.sendMessage(
                        enabled
                                ? "§aĐã bật Night Vision."
                                : "§eĐã tắt Night Vision."
                );

                openMain(player);
            }

            case 22 -> openSpawnEggs(player, 0);

            case 26 -> player.closeInventory();

            default -> {
            }
        }
    }

    private void handleEggClick(
            Player player,
            SettingsMenuHolder holder,
            int slot
    ) {
        if (slot >= 0 && slot < 45) {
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
            case 45 -> openSpawnEggs(
                    player,
                    holder.page() - 1
            );

            case 48 -> openMain(player);

            case 50 -> player.closeInventory();

            case 53 -> openSpawnEggs(
                    player,
                    holder.page() + 1
            );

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
                    "Could not load settings for "
                            + player.getName()
                            + ": "
                            + exception.getMessage()
            );
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        settingsService.unload(
                event.getPlayer().getUniqueId()
        );
    }

    private void applyNightVision(
            Player player,
            boolean enabled
    ) {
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
            player.removePotionEffect(
                    PotionEffectType.NIGHT_VISION
            );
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
        return name + ": "
                + (enabled ? "§aBẬT" : "§cTẮT");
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
            settingsService.clear();
            settingsService = null;
        }
    }
          }
