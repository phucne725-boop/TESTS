
package vn.phuc.pscore.spawn;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.WorldBorder;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.admintool.AdminToolBuildingFeatureModule;
import vn.phuc.pscore.auth.VoidChunkGenerator;
import vn.phuc.pscore.role.RoleDisplayService;
import vn.phuc.pscore.sound.SoundCue;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Eco Spawn void world, protection and Owner build mode commands. */
public final class SpawnFeatureModule
        implements PSCore.FeatureModule, Listener {

    private PSCore plugin;
    private SpawnService spawnService;
    private RoleDisplayService roles;
    private boolean buildUnlocked;
    private final Map<UUID, GameMode> previousModes = new HashMap<>();

    @Override
    public void enable(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.roles = plugin.requireFeature(RoleDisplayService.class);
        this.spawnService = new SpawnService(plugin);
        this.spawnService.initialize();

        Bukkit.getPluginManager().registerEvents(this, plugin);
        register("spawn", this::spawnCommand);
        register("unlockspawn", this::unlockCommand);
        register("lockspawn", this::lockCommand);

        plugin.getLogger().info(
                "Eco Spawn void world and protection enabled: "
                        + spawnService.getWorld().getName()
        );
    }

    private void register(String name, CommandExecutor executor) {
        PluginCommand command = plugin.getCommand(name);
        if (command == null) {
            throw new IllegalStateException(
                    "Command '" + name + "' is missing from plugin.yml."
            );
        }
        command.setExecutor(executor);
    }

    private boolean requireOwner(CommandSender sender) {
        if (roles.isOwner(sender)) {
            return true;
        }
        sender.sendMessage("§cChỉ Owner mới được sử dụng lệnh này.");
        return false;
    }

    private boolean spawnCommand(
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
            player.sendMessage("§eSử dụng: /spawn");
            return true;
        }

        boolean success = player.teleport(spawnService.getSpawnLocation());
        player.sendMessage(success
                ? "§aĐã dịch chuyển về Spawn."
                : "§cKhông thể dịch chuyển về Spawn.");

        plugin.getSoundService().play(
                player,
                success ? SoundCue.HOME : SoundCue.FAILURE
        );
        return true;
    }

    private boolean unlockCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        if (!requireOwner(sender)) {
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Owner cần vào game để mở chế độ xây Spawn.");
            return true;
        }
        if (args.length != 0) {
            player.sendMessage("§eSử dụng: /unlockspawn");
            return true;
        }

        if (!player.getWorld().getUID().equals(
                spawnService.getWorld().getUID())) {
            boolean teleported = player.teleport(
                    spawnService.getSpawnLocation()
            );
            if (!teleported) {
                player.sendMessage(
                        "§cKhông thể đưa bạn về Eco Spawn. Building chưa được bật."
                );
                return true;
            }
        }

        AdminToolBuildingFeatureModule building =
                plugin.getFeature(AdminToolBuildingFeatureModule.class);

        if (building == null
                || !building.getEditor().beginBuildMode(player)) {
            player.sendMessage(
                    "§cKhông thể khởi tạo bộ công cụ Building. Spawn vẫn đang khóa."
            );
            return true;
        }

        if (!buildUnlocked) {
            previousModes.put(player.getUniqueId(), player.getGameMode());
        }

        buildUnlocked = true;
        player.setGameMode(GameMode.CREATIVE);
        player.sendMessage(
                "§a§lSpawn đã được mở khóa. §fBạn đang ở Creative và có thể xây dựng."
        );
        plugin.getSoundService().play(player, SoundCue.SUCCESS);
        return true;
    }

    private boolean lockCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        if (!requireOwner(sender)) {
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Owner cần vào game để khóa Spawn.");
            return true;
        }
        if (args.length != 0) {
            player.sendMessage("§eSử dụng: /lockspawn");
            return true;
        }

        AdminToolBuildingFeatureModule building =
                plugin.getFeature(AdminToolBuildingFeatureModule.class);

        if (building == null
                || !building.getEditor().endBuildMode(player)) {
            player.sendMessage(
                    "§cChưa thể khóa Spawn vì túi đồ chưa được khôi phục."
            );
            return true;
        }

        if (player.getWorld().getUID().equals(
                spawnService.getWorld().getUID())) {
            spawnService.saveSpawnLocation(player.getLocation());
        }

        buildUnlocked = false;
        GameMode previous = previousModes.remove(player.getUniqueId());
        player.setGameMode(previous == null ? GameMode.SURVIVAL : previous);
        player.sendMessage(
                "§a§lSpawn đã được khóa. §fQuyền xây dựng đã bị thu hồi và vị trí Spawn đã được lưu."
        );
        plugin.getSoundService().play(player, SoundCue.SUCCESS);
        return true;
    }

    private boolean canBuild(Player player) {
        if (!buildUnlocked || player == null) {
            return false;
        }
        if (roles.isOwner(player)) {
            return true;
        }
        return roles.getRole(player)
                .map(role -> role.id().equalsIgnoreCase("builder"))
                .orElse(false);
    }

    /** Keeps every player inside the Eco Spawn work area and returns void falls safely. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEcoSpawnMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        Location to = event.getTo();
        if (to == null || to.getWorld() == null
                || !spawnService.isSpawnWorld(to.getWorld())) {
            return;
        }

        Location spawn = getSafeSpawnLocation();
        if (to.getY() <= spawn.getY() - 32.0) {
            event.setTo(spawn);
            player.setFallDistance(0.0f);
            return;
        }

        if (Math.abs(to.getX() - spawn.getX()) > 150.0
                || Math.abs(to.getZ() - spawn.getZ()) > 150.0
                || to.getY() > spawn.getY() + 32.0) {
            Location from = event.getFrom();
            if (from.getWorld() == null
                    || !from.getWorld().getUID().equals(to.getWorld().getUID())) {
                event.setTo(spawn);
            } else {
                event.setTo(from);
            }
            player.setFallDistance(0.0f);
        }
    }

    private Location getSafeSpawnLocation() {
        vn.phuc.pscore.admintool.AdminToolBuildingFeatureModule building =
                plugin.getFeature(vn.phuc.pscore.admintool.AdminToolBuildingFeatureModule.class);
        if (building != null) {
            Location configured = building.getConfiguredSpawn(
                    vn.phuc.pscore.cluster.ClusterId.ECO
            );
            if (configured != null) {
                return configured;
            }
        }
        return spawnService.getSpawnLocation();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (spawnService.isSpawnWorld(event.getBlock().getWorld())
                && !canBuild(event.getPlayer())) {
            event.setCancelled(true);
            event.getPlayer().sendMessage("§cSpawn đang được khóa xây dựng.");
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (spawnService.isSpawnWorld(event.getBlock().getWorld())
                && !canBuild(event.getPlayer())) {
            event.setCancelled(true);
            event.getPlayer().sendMessage("§cSpawn đang được khóa xây dựng.");
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() == EquipmentSlot.OFF_HAND) {
            return;
        }
        if (event.getClickedBlock() != null
                && spawnService.isSpawnWorld(event.getClickedBlock().getWorld())
                && event.getClickedBlock().getType() != Material.ENDER_CHEST
                && !canBuild(event.getPlayer())
                && event.getClickedBlock().getType().isInteractable()) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityDamage(EntityDamageEvent event) {
        Entity victim = event.getEntity();
        if (spawnService.isSpawnWorld(victim.getWorld())) {
            event.setCancelled(true);
            if (victim instanceof Player player) {
                player.setFallDistance(0.0f);
            }
        }
    }

    public SpawnService getSpawnService() {
        if (spawnService == null) {
            throw new IllegalStateException("Spawn module is not enabled.");
        }
        return spawnService;
    }

    public boolean isBuildUnlocked() {
        return buildUnlocked;
    }

    public boolean isSpawnWorld(World world) {
        return spawnService != null && spawnService.isSpawnWorld(world);
    }

    @Override
    public void disable() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            GameMode previous = previousModes.get(player.getUniqueId());
            if (previous != null) {
                player.setGameMode(previous);
            }
        }
        previousModes.clear();
        buildUnlocked = false;
        spawnService = null;
        roles = null;
        plugin = null;
    }

    public static final class SpawnService {

        private final PSCore plugin;
        private final File file;

        private YamlConfiguration data;
        private World world;
        private Location spawn;

        private SpawnService(PSCore plugin) {
            this.plugin = plugin;
            this.file = new File(plugin.getDataFolder(), "spawn.yml");
        }

        private void initialize() {
            if (!file.exists()) {
                plugin.saveResource("spawn.yml", false);
            }

            data = YamlConfiguration.loadConfiguration(file);

            String worldName = data.getString(
                    "eco.world",
                    "ps_eco_spawn"
            );

            World loaded = Bukkit.getWorld(worldName);

            if (loaded == null) {
                WorldCreator creator = new WorldCreator(worldName);
                creator.generator(new VoidChunkGenerator());
                creator.generateStructures(false);
                loaded = creator.createWorld();
            }

            if (loaded == null) {
                throw new IllegalStateException(
                        "Could not create Eco Spawn void world: " + worldName
                );
            }

            world = loaded;
            configureWorld();

            int x = data.getInt("eco.x", 0);
            int y = data.getInt("eco.y", 65);
            int z = data.getInt("eco.z", 0);

            if (!data.getBoolean("eco.platform-created", false)) {
                if (world.getBlockAt(x, y - 1, z).getType().isAir()) {
                    createPlatform(
                            x,
                            y - 1,
                            z,
                            data.getInt("eco.platform-radius", 6)
                    );
                }

                data.set("eco.platform-created", true);
                saveConfiguration();
            }

            spawn = new Location(
                    world,
                    x + 0.5,
                    y,
                    z + 0.5,
                    (float) data.getDouble("eco.yaw", 0.0),
                    (float) data.getDouble("eco.pitch", 0.0)
            );

            world.setSpawnLocation(x, y, z);
            configureSpawnBorder();
        }

        private void configureWorld() {
            world.setPVP(false);
            world.setStorm(false);
            world.setThundering(false);
            world.setTime(6000L);
            world.setGameRule(GameRule.DO_MOB_SPAWNING, false);
            world.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
            world.setGameRule(GameRule.DO_WEATHER_CYCLE, false);
            world.setGameRule(GameRule.DO_FIRE_TICK, false);
            world.setGameRule(GameRule.DO_MOB_LOOT, false);
            world.setGameRule(GameRule.DO_TILE_DROPS, true);
            world.setGameRule(GameRule.ANNOUNCE_ADVANCEMENTS, false);
        }

        private void configureSpawnBorder() {
            if (world == null || spawn == null) {
                return;
            }
            WorldBorder border = world.getWorldBorder();
            border.setCenter(spawn.getX(), spawn.getZ());
            border.setSize(300.0);
        }

        private void saveConfiguration() {
            try {
                data.save(file);
            } catch (IOException exception) {
                throw new IllegalStateException(
                        "Could not save spawn.yml.",
                        exception
                );
            }
        }

        private void createPlatform(
                int centerX,
                int y,
                int centerZ,
                int radius
        ) {
            int safeRadius = Math.max(3, Math.min(32, radius));

            for (int x = centerX - safeRadius;
                 x <= centerX + safeRadius;
                 x++) {

                for (int z = centerZ - safeRadius;
                     z <= centerZ + safeRadius;
                     z++) {

                    world.getBlockAt(x, y, z).setType(
                            Material.SMOOTH_STONE,
                            false
                    );

                    world.getBlockAt(x, y + 1, z).setType(
                            Material.AIR,
                            false
                    );

                    world.getBlockAt(x, y + 2, z).setType(
                            Material.AIR,
                            false
                    );
                }
            }
        }

        public Location getSpawnLocation() {
            if (spawn == null) {
                throw new IllegalStateException(
                        "Eco Spawn is not initialized."
                );
            }
            return spawn.clone();
        }

        public World getWorld() {
            if (world == null) {
                throw new IllegalStateException(
                        "Eco Spawn is not initialized."
                );
            }
            return world;
        }

        public boolean isSpawnWorld(World candidate) {
            return candidate != null
                    && world != null
                    && candidate.getUID().equals(world.getUID());
        }

        public void saveSpawnLocation(Location location) {
            if (location == null
                    || !isSpawnWorld(location.getWorld())) {
                throw new IllegalArgumentException(
                        "Spawn location must be inside the Eco Spawn world."
                );
            }

            data.set("eco.x", location.getBlockX());
            data.set("eco.y", location.getBlockY());
            data.set("eco.z", location.getBlockZ());
            data.set("eco.yaw", location.getYaw());
            data.set("eco.pitch", location.getPitch());

            saveConfiguration();

            spawn = location.clone();
            configureSpawnBorder();

            world.setSpawnLocation(
                    location.getBlockX(),
                    location.getBlockY(),
                    location.getBlockZ()
            );
        }
    }
}
