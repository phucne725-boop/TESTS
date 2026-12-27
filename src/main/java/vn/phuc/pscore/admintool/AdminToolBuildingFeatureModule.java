package vn.phuc.pscore.admintool;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.cluster.ClusterFeatureModule;
import vn.phuc.pscore.cluster.ClusterId;
import vn.phuc.pscore.role.RoleDisplayService;
import vn.phuc.pscore.sound.SoundCue;
import vn.phuc.pscore.teleport.TeleportListener;

import java.io.File;
import java.io.IOException;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/** Adds Building and per-cluster Set Spawn controls to the existing AdminTool GUIs. */
public final class AdminToolBuildingFeatureModule
        implements PSCore.FeatureModule, Listener {

    private static final String ADMIN_TOOL_TITLE = "§8PS-SMP §7» §6AdminTool";
    private static final String MORE_TITLE = "§8PS-SMP §7» §6More";

    private PSCore plugin;
    private RoleDisplayService roles;
    private ClusterFeatureModule clusters;
    private AdminToolBuildingEditor editor;
    private File spawnFile;
    private YamlConfiguration spawnConfig;

    private final Map<ClusterId, Location> spawnOverrides =
            new EnumMap<>(ClusterId.class);

    @Override
    public void enable(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.roles = plugin.requireFeature(RoleDisplayService.class);
        this.clusters = plugin.requireFeature(ClusterFeatureModule.class);

        this.editor = new AdminToolBuildingEditor(
                plugin,
                roles,
                clusters
        );

        loadSpawnOverrides();

        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getPluginManager().registerEvents(editor, plugin);

        editor.start();

        plugin.getLogger().info(
                "AdminTool Building editor and cluster spawn overrides enabled."
        );
    }

    /** Adds the Building and Set Spawn icons to the original menus. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryOpen(InventoryOpenEvent event) {
        if (!(event.getPlayer() instanceof Player player)
                || !roles.isOwner(player)) {
            return;
        }

        Inventory inventory = event.getInventory();
        String title = event.getView().getTitle();

        if (ADMIN_TOOL_TITLE.equals(title) && inventory.getSize() == 54) {
            inventory.setItem(41, item(
                    Material.BRICKS,
                    "§a§lBUILDING",
                    "§7Bộ công cụ sẽ tự xuất hiện khi /unlockspawn.",
                    "§7Dùng trực tiếp item để chọn, Fill, Copy, Undo/Redo.",
                    "§eNhấn để xem hướng dẫn Building."
            ));
            return;
        }

        if (MORE_TITLE.equals(title) && inventory.getSize() == 27) {
            inventory.setItem(19, item(
                    Material.COMPASS,
                    "§b§lSET SPAWN ECO",
                    "§7Lưu đúng vị trí đứng và hướng nhìn hiện tại.",
                    "§7Bạn phải đứng trong Spawn world của Eco.",
                    "§eNhấn để đặt /spawn của Eco."
            ));

            inventory.setItem(21, item(
                    Material.COMPASS,
                    "§a§lSET SPAWN SURVIVAL",
                    "§7Lưu đúng vị trí đứng và hướng nhìn hiện tại.",
                    "§7Bạn phải đứng trong Spawn world của Survival.",
                    "§eNhấn để đặt /spawn của Survival."
            ));
        }
    }

    /** Handles the two injected buttons after the original AdminTool listeners. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)
                || event.getClickedInventory() != event.getView().getTopInventory()) {
            return;
        }

        if (!roles.isOwner(player)) {
            return;
        }

        String title = event.getView().getTitle();
        int slot = event.getRawSlot();

        if (ADMIN_TOOL_TITLE.equals(title) && slot == 41) {
            event.setCancelled(true);
            editor.openMain(player);
            return;
        }

        if (MORE_TITLE.equals(title) && (slot == 19 || slot == 21)) {
            event.setCancelled(true);
            setSpawn(
                    player,
                    slot == 19 ? ClusterId.ECO : ClusterId.SURVIVAL
            );
        }
    }

    /** Replaces /spawn only after an Owner has saved a custom position for that cluster. */
    @EventHandler(
            priority = EventPriority.HIGHEST,
            ignoreCancelled = true
    )
    public void onSpawnCommand(PlayerCommandPreprocessEvent event) {
        String[] parts = event.getMessage().trim().split("\\s+");

        if (parts.length != 1 || !isSpawnLabel(parts[0])) {
            return;
        }

        Player player = event.getPlayer();
        ClusterId cluster = clusters.getCluster(player).orElse(null);

        if (cluster == null) {
            return;
        }

        Location destination = spawnOverrides.get(cluster);

        if (destination == null || destination.getWorld() == null) {
            return;
        }

        event.setCancelled(true);

        TeleportListener teleport =
                plugin.getFeature(TeleportListener.class);

        if (teleport == null) {
            player.sendMessage("§cHệ thống dịch chuyển chưa sẵn sàng.");
            plugin.getSoundService().play(player, SoundCue.FAILURE);
            return;
        }

        boolean started = teleport.getCountdownService().start(
                player,
                destination.clone(),
                "Spawn cụm " + cluster.displayName()
        );

        if (!started) {
            plugin.getSoundService().play(player, SoundCue.FAILURE);
        }
    }

    private boolean isSpawnLabel(String rawLabel) {
        String label = rawLabel.startsWith("/")
                ? rawLabel.substring(1)
                : rawLabel;

        label = label.toLowerCase(Locale.ROOT);

        return label.equals("spawn")
                || label.equals("minecraft:spawn");
    }

    private void setSpawn(Player player, ClusterId cluster) {
        World expectedWorld = clusters.getSpawnWorld(cluster);

        if (expectedWorld == null
                || !player.getWorld().getUID().equals(expectedWorld.getUID())) {
            player.sendMessage(
                    "§cBạn phải đứng trong Spawn world của cụm "
                            + cluster.displayName() + " để lưu Spawn."
            );
            plugin.getSoundService().play(player, SoundCue.FAILURE);
            return;
        }

        Location location = player.getLocation().clone();

        if (location.getY() < location.getWorld().getMinHeight()
                || location.getY() >= location.getWorld().getMaxHeight() - 1) {
            player.sendMessage(
                    "§cVị trí đứng không hợp lệ để đặt Spawn."
            );
            return;
        }

        Block feet = location.getBlock();
        Block head = feet.getRelative(0, 1, 0);
        Block floor = feet.getRelative(0, -1, 0);

        if (!feet.isPassable()
                || !head.isPassable()
                || !floor.getType().isSolid()) {
            player.sendMessage(
                    "§cSpawn cần có sàn đứng và khoảng trống an toàn cho đầu/người chơi."
            );
            plugin.getSoundService().play(player, SoundCue.FAILURE);
            return;
        }

        String path = cluster.key();

        spawnConfig.set(path + ".world", location.getWorld().getName());
        spawnConfig.set(path + ".x", location.getX());
        spawnConfig.set(path + ".y", location.getY());
        spawnConfig.set(path + ".z", location.getZ());
        spawnConfig.set(path + ".yaw", location.getYaw());
        spawnConfig.set(path + ".pitch", location.getPitch());

        try {
            spawnConfig.save(spawnFile);
        } catch (IOException exception) {
            plugin.getLogger().warning(
                    "Could not save AdminTool spawn for " + cluster.key()
                            + ": " + exception.getMessage()
            );
            player.sendMessage(
                    "§cKhông thể lưu Spawn vào file cấu hình."
            );
            plugin.getSoundService().play(player, SoundCue.FAILURE);
            return;
        }

        spawnOverrides.put(cluster, location);

        player.sendMessage(
                "§aĐã lưu Spawn " + cluster.displayName()
                        + " đúng tọa độ và hướng nhìn hiện tại."
        );
        player.sendMessage(
                "§7Lệnh /spawn của cụm này sẽ chuyển đến vị trí mới sau countdown."
        );

        plugin.getSoundService().play(player, SoundCue.SUCCESS);
    }

    private void loadSpawnOverrides() {
        spawnFile = new File(
                plugin.getDataFolder(),
                "admintool-spawns.yml"
        );

        spawnConfig = YamlConfiguration.loadConfiguration(spawnFile);

        for (ClusterId cluster : ClusterId.values()) {
            String path = cluster.key();

            ConfigurationSection section =
                    spawnConfig.getConfigurationSection(path);

            if (section == null) {
                continue;
            }

            String worldName = section.getString("world", "");
            World world = Bukkit.getWorld(worldName);

            if (world == null) {
                plugin.getLogger().warning(
                        "AdminTool spawn override skipped; world is not loaded: "
                                + worldName
                );
                continue;
            }

            World expectedWorld = clusters.getSpawnWorld(cluster);

            if (expectedWorld == null
                    || !world.getUID().equals(expectedWorld.getUID())) {
                plugin.getLogger().warning(
                        "AdminTool spawn override skipped; world does not belong to cluster "
                                + path
                );
                continue;
            }

            Location location = new Location(
                    world,
                    section.getDouble("x"),
                    section.getDouble("y"),
                    section.getDouble("z"),
                    (float) section.getDouble("yaw"),
                    (float) section.getDouble("pitch")
            );

            if (location.getY() >= world.getMinHeight()
                    && location.getY() < world.getMaxHeight() - 1) {
                spawnOverrides.put(cluster, location);
            }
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
            meta.setLore(List.of(lore));
            stack.setItemMeta(meta);
        }

        return stack;
    }

    public AdminToolBuildingEditor getEditor() {
        if (editor == null) {
            throw new IllegalStateException(
                    "AdminTool Building editor is not enabled."
            );
        }
        return editor;
    }

    @Override
    public void disable() {
        if (editor != null) {
            editor.disable();
            editor = null;
        }

        spawnOverrides.clear();

        plugin = null;
        roles = null;
        clusters = null;
        spawnConfig = null;
        spawnFile = null;
    }
}
