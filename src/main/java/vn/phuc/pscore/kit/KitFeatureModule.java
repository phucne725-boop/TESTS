package vn.phuc.pscore.kit;

import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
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
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ArmorMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.trim.ArmorTrim;
import org.bukkit.inventory.meta.trim.TrimMaterial;
import org.bukkit.inventory.meta.trim.TrimPattern;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.database.DatabaseManager;
import vn.phuc.pscore.sound.SoundCue;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** One-time-per-item starter kit with a persistent 24-hour reset cycle. */
public final class KitFeatureModule
        implements PSCore.FeatureModule, CommandExecutor, Listener {

    private static final long RESET_INTERVAL_MILLIS = 24L * 60L * 60L * 1000L;
    private static final int MENU_SIZE = 27;
    private static final int[] MENU_SLOTS = {
            10, 11, 12, 13, 19, 20, 21, 22, 23, 25
    };

    private static final Reward[] REWARDS = {
            new Reward(Material.IRON_HELMET, 1, "Mũ sắt có Armor Trim"),
            new Reward(Material.IRON_CHESTPLATE, 1, "Áo giáp sắt có Armor Trim"),
            new Reward(Material.IRON_LEGGINGS, 1, "Quần sắt có Armor Trim"),
            new Reward(Material.IRON_BOOTS, 1, "Ủng sắt có Armor Trim"),
            new Reward(Material.IRON_SWORD, 1, "Kiếm sắt"),
            new Reward(Material.IRON_AXE, 1, "Rìu sắt"),
            new Reward(Material.IRON_PICKAXE, 1, "Cuốc chim sắt"),
            new Reward(Material.IRON_SHOVEL, 1, "Xẻng sắt"),
            new Reward(Material.SHIELD, 1, "Khiên"),
            new Reward(Material.GOLDEN_APPLE, 5, "Táo vàng x5")
    };

    private PSCore plugin;
    private KitRepository repository;
    private String trimPatternKey;
    private String trimMaterialKey;

    @Override
    public void enable(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.repository = new KitRepository(plugin.getDatabaseManager());
        this.trimPatternKey = plugin.getConfig().getString(
                "kit.armor-trim.pattern",
                "sentry"
        );
        this.trimMaterialKey = plugin.getConfig().getString(
                "kit.armor-trim.material",
                "amethyst"
        );

        PluginCommand command = plugin.getCommand("kit");
        if (command == null) {
            throw new IllegalStateException(
                    "Command 'kit' is missing from plugin.yml."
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
            sender.sendMessage("Lệnh này chỉ dành cho người chơi.");
            return true;
        }
        if (args.length != 0) {
            player.sendMessage("§eSử dụng: §f/kit");
            return true;
        }

        try {
            openKit(player);
        } catch (RuntimeException exception) {
            plugin.getLogger().warning(
                    "Could not open kit menu for " + player.getName()
                            + ": " + exception.getMessage()
            );
            player.sendMessage("§cKhông thể mở Kit lúc này. Dữ liệu nhận Kit vẫn được giữ.");
        }
        return true;
    }

    private void openKit(Player player) {
        KitState state = repository.getOrStartCycle(player.getUniqueId());
        KitHolder holder = new KitHolder(player.getUniqueId());
        Inventory inventory = Bukkit.createInventory(
                holder,
                MENU_SIZE,
                "§8PS-Smp §7» §aStarter Kit"
        );
        holder.bind(inventory);

        ItemStack frame = namedItem(
                Material.GRAY_STAINED_GLASS_PANE,
                " ",
                ""
        );
        for (int slot = 0; slot < MENU_SIZE; slot++) {
            inventory.setItem(slot, frame.clone());
        }

        long remainingMillis = Math.max(0L, state.resetAt() - System.currentTimeMillis());
        inventory.setItem(
                4,
                namedItem(
                        Material.KNOWLEDGE_BOOK,
                        "§a§lSTARTER KIT",
                        "§7Mỗi món chỉ nhận được một lần trong chu kỳ.",
                        "§7Thời gian làm mới: §e" + formatDuration(remainingMillis),
                        "§8Món chưa nhận sẽ mất khi chu kỳ hết hạn.",
                        "§eNhấn vào từng món để nhận."
                )
        );

        for (int index = 0; index < REWARDS.length; index++) {
            int slot = MENU_SLOTS[index];
            boolean claimed = state.isClaimed(index);
            ItemStack display = claimed
                    ? namedItem(
                            Material.GRAY_DYE,
                            "§8Đã nhận: §7" + REWARDS[index].displayName(),
                            "§7Món này đã được nhận trong chu kỳ hiện tại.",
                            "§7Sẽ mở lại sau khi hết 24 giờ."
                    )
                    : createReward(index);

            if (!claimed) {
                ItemMeta meta = display.getItemMeta();
                if (meta != null) {
                    meta.setDisplayName("§f" + REWARDS[index].displayName());
                    meta.setLore(java.util.List.of(
                            "§aChưa nhận",
                            "§eNhấn để lấy vật phẩm này."
                    ));
                    display.setItemMeta(meta);
                }
            }
            inventory.setItem(slot, display);
        }

        inventory.setItem(
                16,
                namedItem(
                        Material.CLOCK,
                        "§eLàm mới sau 24 giờ",
                        "§7Chu kỳ hiện tại kết thúc sau:",
                        "§f" + formatDuration(remainingMillis),
                        "§7Vật phẩm chưa nhận sẽ không được cộng dồn."
                )
        );

        plugin.getSoundService().play(player, SoundCue.GUI_OPEN);
        player.openInventory(inventory);
    }

    @EventHandler
    public void onKitInventoryClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof KitHolder holder)) {
            return;
        }

        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)
                || !holder.playerId().equals(player.getUniqueId())
                || event.getClickedInventory() != event.getView().getTopInventory()) {
            return;
        }

        int index = indexForSlot(event.getRawSlot());
        if (index < 0) {
            return;
        }

        try {
            claimReward(player, index);
        } catch (RuntimeException exception) {
            plugin.getLogger().warning(
                    "Could not process kit claim for " + player.getName()
                            + ": " + exception.getMessage()
            );
            player.sendMessage("§cKhông thể nhận vật phẩm. Hãy thử lại; trạng thái nhận chưa bị xóa.");
        }
    }

    @EventHandler
    public void onKitInventoryDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof KitHolder) {
            event.setCancelled(true);
        }
    }

    private void claimReward(Player player, int index) {
        ItemStack reward = createReward(index);
        if (!canFit(player.getInventory(), reward)) {
            player.sendMessage("§cTúi đồ không đủ chỗ. Hãy dọn túi rồi nhận lại.");
            return;
        }

        boolean claimed = repository.claim(
                player.getUniqueId(),
                index,
                System.currentTimeMillis()
        );
        if (!claimed) {
            player.sendMessage("§eBạn đã nhận món này rồi hoặc chu kỳ vừa được làm mới.");
            openKit(player);
            return;
        }

        Map<Integer, ItemStack> leftovers = player.getInventory().addItem(reward);
        for (ItemStack leftover : leftovers.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), leftover);
        }

        player.sendMessage("§aĐã nhận: §f" + REWARDS[index].displayName() + "§a.");
        plugin.getSoundService().play(player, SoundCue.SUCCESS);
        openKit(player);
    }

    private boolean canFit(PlayerInventory inventory, ItemStack item) {
        int remaining = item.getAmount();
        int maxStack = item.getMaxStackSize();

        for (ItemStack content : inventory.getStorageContents()) {
            if (content == null || content.getType().isAir()) {
                remaining -= maxStack;
            } else if (content.isSimilar(item)) {
                remaining -= Math.max(
                        0,
                        content.getMaxStackSize() - content.getAmount()
                );
            }
            if (remaining <= 0) {
                return true;
            }
        }
        return remaining <= 0;
    }

    private ItemStack createReward(int index) {
        Reward reward = REWARDS[index];
        ItemStack item = new ItemStack(reward.material(), reward.amount());
        if (isIronArmor(reward.material())) {
            applyArmorTrim(item);
        }
        return item;
    }

    private boolean isIronArmor(Material material) {
        return material == Material.IRON_HELMET
                || material == Material.IRON_CHESTPLATE
                || material == Material.IRON_LEGGINGS
                || material == Material.IRON_BOOTS;
    }

    private void applyArmorTrim(ItemStack item) {
        ItemMeta rawMeta = item.getItemMeta();
        if (!(rawMeta instanceof ArmorMeta armorMeta)) {
            return;
        }

        try {
            Registry<TrimPattern> patternRegistry = RegistryAccess.registryAccess()
                    .getRegistry(RegistryKey.TRIM_PATTERN);
            Registry<TrimMaterial> materialRegistry = RegistryAccess.registryAccess()
                    .getRegistry(RegistryKey.TRIM_MATERIAL);
            TrimPattern pattern = patternRegistry.get(
                    NamespacedKey.minecraft(normalizeKey(trimPatternKey))
            );
            TrimMaterial material = materialRegistry.get(
                    NamespacedKey.minecraft(normalizeKey(trimMaterialKey))
            );

            if (pattern == null || material == null) {
                plugin.getLogger().warning(
                        "Invalid Kit armor trim. pattern=" + trimPatternKey
                                + ", material=" + trimMaterialKey
                                + ". The iron armor will be given without trim."
                );
                return;
            }

            armorMeta.setTrim(new ArmorTrim(material, pattern));
            item.setItemMeta(armorMeta);
        } catch (RuntimeException exception) {
            plugin.getLogger().warning(
                    "Could not apply Kit armor trim: " + exception.getMessage()
            );
        }
    }

    private String normalizeKey(String value) {
        return value == null || value.isBlank()
                ? "sentry"
                : value.trim().toLowerCase(java.util.Locale.ROOT);
    }

    private ItemStack namedItem(
            Material material,
            String name,
            String... lore
    ) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            meta.setLore(java.util.Arrays.asList(lore));
            item.setItemMeta(meta);
        }
        return item;
    }

    private int indexForSlot(int slot) {
        for (int index = 0; index < MENU_SLOTS.length; index++) {
            if (MENU_SLOTS[index] == slot) {
                return index;
            }
        }
        return -1;
    }

    private String formatDuration(long millis) {
        long totalSeconds = Math.max(0L, millis / 1000L);
        long hours = totalSeconds / 3600L;
        long minutes = (totalSeconds % 3600L) / 60L;
        long seconds = totalSeconds % 60L;
        return String.format(
                java.util.Locale.ROOT,
                "%02d:%02d:%02d",
                hours,
                minutes,
                seconds
        );
    }

    private record Reward(Material material, int amount, String displayName) { }

    private static final class KitHolder implements InventoryHolder {
        private final UUID playerId;
        private Inventory inventory;

        private KitHolder(UUID playerId) {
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

    private record KitState(long resetAt, int claimedMask) {
        private boolean isClaimed(int index) {
            return (claimedMask & (1 << index)) != 0;
        }
    }

    private static final class KitRepository {
        private final DatabaseManager database;

        private KitRepository(DatabaseManager database) {
            this.database = Objects.requireNonNull(database, "database");
        }

        private KitState getOrStartCycle(UUID playerId) {
            long now = System.currentTimeMillis();
            try (Connection connection = database.getConnection()) {
                KitState existing = select(connection, playerId);
                if (existing != null && existing.resetAt() > now) {
                    return existing;
                }

                long resetAt = now + RESET_INTERVAL_MILLIS;
                try (PreparedStatement statement = connection.prepareStatement("""
                        INSERT INTO player_kit_state (
                            player_uuid, reset_at, claimed_mask, updated_at
                        ) VALUES (?, ?, 0, ?)
                        ON CONFLICT(player_uuid) DO UPDATE SET
                            reset_at = excluded.reset_at,
                            claimed_mask = 0,
                            updated_at = excluded.updated_at
                        """)) {
                    statement.setString(1, playerId.toString());
                    statement.setLong(2, resetAt);
                    statement.setLong(3, now);
                    statement.executeUpdate();
                }
                return new KitState(resetAt, 0);
            } catch (SQLException exception) {
                throw new IllegalStateException(
                        "Could not read or reset Kit state for " + playerId,
                        exception
                );
            }
        }

        private boolean claim(UUID playerId, int index, long now) {
            getOrStartCycle(playerId);
            int bit = 1 << index;
            try (Connection connection = database.getConnection();
                 PreparedStatement statement = connection.prepareStatement("""
                         UPDATE player_kit_state
                         SET claimed_mask = claimed_mask | ?, updated_at = ?
                         WHERE player_uuid = ?
                           AND reset_at > ?
                           AND (claimed_mask & ?) = 0
                         """)) {
                statement.setInt(1, bit);
                statement.setLong(2, now);
                statement.setString(3, playerId.toString());
                statement.setLong(4, now);
                statement.setInt(5, bit);
                return statement.executeUpdate() == 1;
            } catch (SQLException exception) {
                throw new IllegalStateException(
                        "Could not save Kit claim for " + playerId,
                        exception
                );
            }
        }

        private KitState select(Connection connection, UUID playerId)
                throws SQLException {
            try (PreparedStatement statement = connection.prepareStatement("""
                    SELECT reset_at, claimed_mask
                    FROM player_kit_state
                    WHERE player_uuid = ?
                    """)) {
                statement.setString(1, playerId.toString());
                try (ResultSet result = statement.executeQuery()) {
                    if (!result.next()) {
                        return null;
                    }
                    return new KitState(
                            result.getLong("reset_at"),
                            result.getInt("claimed_mask")
                    );
                }
            }
        }
    }
      }
