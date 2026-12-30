
package vn.phuc.pscore.cluster;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.WorldCreator;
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
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerCommandSendEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.inventory.meta.ItemMeta;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.admintool.AdminToolBuildingFeatureModule;
import vn.phuc.pscore.auth.VoidChunkGenerator;
import vn.phuc.pscore.endworld.EndWorldFeatureModule;
import vn.phuc.pscore.endworld.EndWorldService;
import vn.phuc.pscore.role.RoleDisplayService;
import vn.phuc.pscore.sound.SoundCue;
import vn.phuc.pscore.spawn.SpawnFeatureModule;
import vn.phuc.pscore.teleport.CombatLogDeathEvent;
import vn.phuc.pscore.teleport.CombatTagListener;
import vn.phuc.pscore.teleport.TeleportListener;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Owns cluster selection, independent worlds, player-state isolation,
 * cluster-aware teleport routing and Survival command restrictions.
 */
public final class ClusterFeatureModule
        implements PSCore.FeatureModule, Listener {

    private static final String SELECTION_TITLE = "§8Chọn cụm máy chủ";
    private static final String AUTH_TEXT_TAG = "pscore-auth-welcome";
    private static final long BACK_WINDOW_MILLIS = 5 * 60 * 1000L;

    private static final Set<String> SURVIVAL_COMMANDS = Set.of(
            "spawn", "tpa", "tp", "tpahere", "tphere", "tpauto",
            "nv", "back", "msg", "tell", "w", "whisper",
            "r", "reply", "tpaccept", "tpdeny", "team", "teamchat",
            "setting", "tab", "unlockspawn", "lockspawn", "mode", "rtp"
    );

    private static final Set<String> ALWAYS_BLOCKED_COMMANDS = Set.of(
            "plugin", "plugins", "pl", "seed"
    );

    private PSCore plugin;
    private ClusterPlayerStateStore stateStore;
    private RoleDisplayService roles;
    private EndWorldService endWorldService;
    private YamlConfiguration spawnData;
    private File spawnFile;

    private final Map<ClusterId, ClusterWorlds> worlds =
            new EnumMap<>(ClusterId.class);
    private final Map<UUID, ClusterId> activeClusters = new HashMap<>();
    private final Set<UUID> selectionPending = new HashSet<>();
    private final Map<UUID, GameMode> previousSurvivalSpawnModes = new HashMap<>();
    private boolean survivalSpawnUnlocked;
    private BukkitTask autosaveTask;

    @Override
    public void enable(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.stateStore = new ClusterPlayerStateStore(plugin);
        this.roles = plugin.requireFeature(RoleDisplayService.class);
        this.endWorldService = plugin.requireFeature(
                EndWorldFeatureModule.class
        ).getService();

        loadSpawnConfiguration();
        initializeClusterWorlds();
        registerEvents();
        registerCommands();
        createAuthWelcomeDisplay();
        startAutosave();

        plugin.getLogger().info(
                "Cluster system enabled: ECO and SURVIVAL, with isolated End worlds."
        );
    }

    private void loadSpawnConfiguration() {
        spawnFile = new File(plugin.getDataFolder(), "spawn.yml");
        if (!spawnFile.exists()) {
            plugin.saveResource("spawn.yml", false);
        }

        spawnData = YamlConfiguration.loadConfiguration(spawnFile);
        boolean changed = false;

        changed |= setDefault("auth.world", "auth_lobby");
        changed |= setDefault("auth.x", 0);
        changed |= setDefault("auth.y", 100);
        changed |= setDefault("auth.z", 0);
        changed |= setDefault("auth.platform-radius", 4);
        changed |= setDefault("auth.timeout-seconds", 120);
        changed |= setDefault("auth.text-display.enabled", true);
        changed |= setDefault("auth.text-display.x", 0.5);
        changed |= setDefault("auth.text-display.y", 104.0);
        changed |= setDefault("auth.text-display.z", 4.5);

        changed |= setDefault("eco.world", "ps_eco_spawn");
        changed |= setDefault("eco.x", 0);
        changed |= setDefault("eco.y", 65);
        changed |= setDefault("eco.z", 0);
        changed |= setDefault("eco.yaw", 0.0);
        changed |= setDefault("eco.pitch", 0.0);
        changed |= setDefault("eco.platform-radius", 6);
        changed |= setDefault("eco.overworld", "world");
        changed |= setDefault("eco.nether", "world_nether");

        changed |= setDefault("survival.world", "ps_survival_spawn");
        changed |= setDefault("survival.x", 0);
        changed |= setDefault("survival.y", 65);
        changed |= setDefault("survival.z", 0);
        changed |= setDefault("survival.yaw", 0.0);
        changed |= setDefault("survival.pitch", 0.0);
        changed |= setDefault("survival.platform-radius", 6);
        changed |= setDefault("survival.overworld", "ps_survival");
        changed |= setDefault("survival.nether", "ps_survival_nether");

        if (changed) {
            saveSpawnConfiguration();
        }
    }

    private boolean setDefault(String path, Object value) {
        if (spawnData.contains(path)) {
            return false;
        }
        spawnData.set(path, value);
        return true;
    }

    private void saveSpawnConfiguration() {
        try {
            spawnData.save(spawnFile);
        } catch (IOException exception) {
            throw new IllegalStateException(
                    "Could not save spawn.yml.",
                    exception
            );
        }
    }

    private void initializeClusterWorlds() {
        for (ClusterId cluster : ClusterId.values()) {
            String prefix = cluster.key();
            String spawnName = spawnData.getString(
                    prefix + ".world",
                    cluster == ClusterId.ECO
                            ? "ps_eco_spawn"
                            : "ps_survival_spawn"
            );
            String overworldName = spawnData.getString(
                    prefix + ".overworld",
                    cluster == ClusterId.ECO ? "world" : "ps_survival"
            );
            String netherName = spawnData.getString(
                    prefix + ".nether",
                    cluster == ClusterId.ECO
                            ? "world_nether"
                            : "ps_survival_nether"
            );

            World spawnWorld = loadVoidWorld(spawnName);
            World overworld = loadEnvironmentWorld(
                    overworldName,
                    World.Environment.NORMAL
            );
            World nether = loadEnvironmentWorld(
                    netherName,
                    World.Environment.NETHER
            );

            Location spawn = readSpawnLocation(cluster, spawnWorld);
            worlds.put(
                    cluster,
                    new ClusterWorlds(spawnWorld, spawn, overworld, nether)
            );

            configureSpawnBorder(spawnWorld, spawn);
            configureBorder(overworld, 50_000.0);
            configureBorder(nether, 6_250.0);
        }

        validateWorldSeparation();
    }

    private World loadVoidWorld(String worldName) {
        if (worldName == null || worldName.isBlank()) {
            throw new IllegalStateException("Spawn world name cannot be empty.");
        }

        World world = Bukkit.getWorld(worldName);
        if (world == null) {
            WorldCreator creator = new WorldCreator(worldName);
            creator.generator(new VoidChunkGenerator());
            creator.generateStructures(false);
            world = creator.createWorld();
        }
        if (world == null) {
            throw new IllegalStateException(
                    "Could not create Spawn void world: " + worldName
            );
        }
        configureSafeWorld(world, true);
        return world;
    }

    private World loadEnvironmentWorld(
            String worldName,
            World.Environment environment
    ) {
        if (worldName == null || worldName.isBlank()) {
            throw new IllegalStateException("Cluster world name cannot be empty.");
        }

        World world = Bukkit.getWorld(worldName);
        if (world == null) {
            world = new WorldCreator(worldName)
                    .environment(environment)
                    .createWorld();
        }
        if (world == null || world.getEnvironment() != environment) {
            throw new IllegalStateException(
                    "Could not load cluster world with environment "
                            + environment + ": " + worldName
            );
        }
        return world;
    }

    private Location readSpawnLocation(ClusterId cluster, World world) {
        String path = cluster.key();
        int x = spawnData.getInt(path + ".x", 0);
        int y = spawnData.getInt(path + ".y", 65);
        int z = spawnData.getInt(path + ".z", 0);
        int radius = Math.max(
                3,
                Math.min(32, spawnData.getInt(path + ".platform-radius", 6))
        );

        if (!spawnData.getBoolean(path + ".platform-created", false)) {
            createSafePlatform(world, x, y - 1, z, radius);
            spawnData.set(path + ".platform-created", true);
            saveSpawnConfiguration();
        }

        world.setSpawnLocation(x, y, z);
        return new Location(
                world,
                x + 0.5,
                y,
                z + 0.5,
                (float) spawnData.getDouble(path + ".yaw", 0.0),
                (float) spawnData.getDouble(path + ".pitch", 0.0)
        );
    }

    private void createSafePlatform(
            World world,
            int centerX,
            int y,
            int centerZ,
            int radius
    ) {
        for (int x = centerX - radius; x <= centerX + radius; x++) {
            for (int z = centerZ - radius; z <= centerZ + radius; z++) {
                world.getBlockAt(x, y, z).setType(Material.SMOOTH_STONE, false);
                world.getBlockAt(x, y + 1, z).setType(Material.AIR, false);
                world.getBlockAt(x, y + 2, z).setType(Material.AIR, false);
            }
        }
    }

    private void configureSafeWorld(World world, boolean tileDrops) {
        world.setPVP(false);
        world.setStorm(false);
        world.setThundering(false);
        world.setTime(6000L);
        world.setGameRule(GameRule.DO_MOB_SPAWNING, false);
        world.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
        world.setGameRule(GameRule.DO_WEATHER_CYCLE, false);
        world.setGameRule(GameRule.DO_FIRE_TICK, false);
        world.setGameRule(GameRule.DO_MOB_LOOT, false);
        world.setGameRule(GameRule.DO_TILE_DROPS, tileDrops);
        world.setGameRule(GameRule.ANNOUNCE_ADVANCEMENTS, false);
    }

    private void configureBorder(World world, double size) {
        WorldBorder border = world.getWorldBorder();
        border.setCenter(0.0, 0.0);
        border.setSize(size);
    }

    private void configureSpawnBorder(World world, Location spawn) {
        if (world == null || spawn == null) {
            return;
        }
        WorldBorder border = world.getWorldBorder();
        border.setCenter(spawn.getX(), spawn.getZ());
        border.setSize(300.0);
    }

    private void validateWorldSeparation() {
        Set<String> names = new HashSet<>();
        ClusterWorlds eco = worlds.get(ClusterId.ECO);
        ClusterWorlds survival = worlds.get(ClusterId.SURVIVAL);

        addUniqueWorldName(names, eco.spawnWorld().getName());
        addUniqueWorldName(names, eco.overworld().getName());
        addUniqueWorldName(names, eco.nether().getName());
        addUniqueWorldName(names, endWorldService.getWorldName(ClusterId.ECO));

        addUniqueWorldName(names, survival.spawnWorld().getName());
        addUniqueWorldName(names, survival.overworld().getName());
        addUniqueWorldName(names, survival.nether().getName());
        addUniqueWorldName(names, endWorldService.getWorldName(ClusterId.SURVIVAL));

        Set<UUID> ecoIds = new HashSet<>();
        ecoIds.add(eco.spawnWorld().getUID());
        ecoIds.add(eco.overworld().getUID());
        ecoIds.add(eco.nether().getUID());
        World ecoEnd = endWorldService.getLoadedWorld(ClusterId.ECO);
        if (ecoEnd != null) {
            ecoIds.add(ecoEnd.getUID());
        }

        List<World> survivalWorlds = new ArrayList<>(List.of(
                survival.spawnWorld(),
                survival.overworld(),
                survival.nether()
        ));
        World survivalEnd = endWorldService.getLoadedWorld(ClusterId.SURVIVAL);
        if (survivalEnd != null) {
            survivalWorlds.add(survivalEnd);
        }

        for (World world : survivalWorlds) {
            if (ecoIds.contains(world.getUID())) {
                throw new IllegalStateException(
                        "ECO and SURVIVAL must not share a world: "
                                + world.getName()
                );
            }
        }
    }

    private void addUniqueWorldName(Set<String> names, String worldName) {
        if (worldName == null || worldName.isBlank()) {
            throw new IllegalStateException("Cluster world name cannot be empty.");
        }
        String normalized = worldName.trim().toLowerCase(Locale.ROOT);
        if (!names.add(normalized)) {
            throw new IllegalStateException(
                    "ECO and SURVIVAL world configuration contains a duplicate: "
                            + worldName
            );
        }
    }

    private void registerEvents() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    private void startAutosave() {
        autosaveTask = Bukkit.getScheduler().runTaskTimer(
                plugin,
                () -> {
                    for (Player player : Bukkit.getOnlinePlayers()) {
                        ClusterId cluster = activeClusters.get(player.getUniqueId());
                        if (cluster == null || isDuelWorld(player.getWorld())) {
                            continue;
                        }
                        try {
                            saveClusterState(player, cluster);
                        } catch (RuntimeException exception) {
                            plugin.getLogger().warning(
                                    "Could not autosave " + cluster.key()
                                            + " state for " + player.getName()
                                            + ": " + exception.getMessage()
                            );
                        }
                    }
                },
                1_200L,
                1_200L
        );
    }

    private void saveClusterState(Player player, ClusterId cluster) {
        GameMode previous = previousSurvivalSpawnModes.get(player.getUniqueId());
        GameMode current = player.getGameMode();
        if (previous != null && current != previous) {
            player.setGameMode(previous);
        }
        try {
            stateStore.save(player, cluster);
        } finally {
            if (previous != null && current != previous && player.isOnline()) {
                player.setGameMode(current);
            }
        }
    }

    private void restoreTemporarySpawnMode(Player player) {
        GameMode previous = previousSurvivalSpawnModes.remove(player.getUniqueId());
        if (previous != null) {
            player.setGameMode(previous);
        }
    }

    private void registerCommands() {
        register("spawn", this::spawnCommand);
        register("back", this::backCommand);
        register("mode", new ModeCommand(plugin, this));
        wrapSpawnBuildCommand("unlockspawn", true);
        wrapSpawnBuildCommand("lockspawn", false);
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

    private void wrapSpawnBuildCommand(String name, boolean unlock) {
        PluginCommand command = plugin.getCommand(name);
        if (command == null) {
            throw new IllegalStateException(
                    "Command '" + name + "' is missing from plugin.yml."
            );
        }

        CommandExecutor previous = command.getExecutor();
        command.setExecutor((sender, rawCommand, label, args) -> {
            if (sender instanceof Player player
                    && getCluster(player).orElse(ClusterId.ECO) == ClusterId.ECO
                    && previous != null) {
                return previous.onCommand(sender, rawCommand, label, args);
            }
            return unlock
                    ? unlockSurvivalSpawn(sender, args)
                    : lockSurvivalSpawn(sender, args);
        });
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

        ClusterId cluster = getCluster(player).orElse(null);
        if (cluster == null) {
            player.sendMessage("§cBạn cần chọn cụm trước.");
            return true;
        }

        TeleportListener teleport = plugin.getFeature(TeleportListener.class);
        if (teleport == null) {
            player.sendMessage("§cHệ thống dịch chuyển chưa sẵn sàng.");
            plugin.getSoundService().play(player, SoundCue.FAILURE);
            return true;
        }

        boolean started = teleport.getCountdownService().start(
                player,
                getSpawnLocation(cluster),
                "Spawn cụm " + cluster.displayName()
        );
        if (!started) {
            plugin.getSoundService().play(player, SoundCue.FAILURE);
        }
        return true;
    }

    private boolean unlockSurvivalSpawn(CommandSender sender, String[] args) {
        if (!roles.isOwner(sender)) {
            sender.sendMessage("§cChỉ Owner mới được mở khóa Spawn.");
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Owner cần vào game để mở khóa Spawn.");
            return true;
        }
        if (args.length != 0) {
            player.sendMessage("§eSử dụng: /unlockspawn");
            return true;
        }

        if (!player.getWorld().getUID().equals(
                worlds.get(ClusterId.SURVIVAL).spawnWorld().getUID())) {
            boolean teleported = player.teleport(
                    getSpawnLocation(ClusterId.SURVIVAL)
            );
            if (!teleported) {
                player.sendMessage(
                        "§cKhông thể đưa bạn về Spawn Survival. Building chưa được bật."
                );
                return true;
            }
        }

        AdminToolBuildingFeatureModule building =
                plugin.getFeature(AdminToolBuildingFeatureModule.class);

        if (building == null
                || !building.getEditor().beginBuildMode(player)) {
            player.sendMessage(
                    "§cKhông thể khởi tạo bộ công cụ Building. Spawn Survival vẫn đang khóa."
            );
            return true;
        }

        previousSurvivalSpawnModes.putIfAbsent(
                player.getUniqueId(),
                player.getGameMode()
        );
        survivalSpawnUnlocked = true;
        player.setGameMode(GameMode.CREATIVE);
        player.sendMessage("§aĐã mở khóa Spawn Survival. Bạn đang ở Creative.");
        plugin.getSoundService().play(player, SoundCue.SUCCESS);
        return true;
    }

    private boolean lockSurvivalSpawn(CommandSender sender, String[] args) {
        if (!roles.isOwner(sender)) {
            sender.sendMessage("§cChỉ Owner mới được khóa Spawn.");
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
                    "§cChưa thể khóa Spawn Survival vì túi đồ chưa được khôi phục."
            );
            return true;
        }

        if (player.getWorld().getUID().equals(
                worlds.get(ClusterId.SURVIVAL).spawnWorld().getUID())) {
            Location location = player.getLocation();
            spawnData.set("survival.x", location.getBlockX());
            spawnData.set("survival.y", location.getBlockY());
            spawnData.set("survival.z", location.getBlockZ());
            spawnData.set("survival.yaw", location.getYaw());
            spawnData.set("survival.pitch", location.getPitch());
            saveSpawnConfiguration();
            worlds.put(
                    ClusterId.SURVIVAL,
                    new ClusterWorlds(
                            worlds.get(ClusterId.SURVIVAL).spawnWorld(),
                            location.clone(),
                            worlds.get(ClusterId.SURVIVAL).overworld(),
                            worlds.get(ClusterId.SURVIVAL).nether()
                    )
            );
            configureSpawnBorder(
                    worlds.get(ClusterId.SURVIVAL).spawnWorld(),
                    location
            );
        }

        survivalSpawnUnlocked = false;
        GameMode previous = previousSurvivalSpawnModes.remove(
                player.getUniqueId()
        );
        player.setGameMode(previous == null ? GameMode.SURVIVAL : previous);
        player.sendMessage("§aĐã khóa Spawn Survival và thu hồi quyền xây dựng.");
        plugin.getSoundService().play(player, SoundCue.SUCCESS);
        return true;
    }

    private boolean backCommand(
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
            player.sendMessage("§eSử dụng: /back");
            return true;
        }

        ClusterId current = getCluster(player).orElse(null);
        if (current == null) {
            player.sendMessage("§cBạn chưa chọn cụm.");
            return true;
        }
        if (current != ClusterId.SURVIVAL) {
            player.sendMessage("§cLệnh /back chỉ dùng trong cụm Survival.");
            plugin.getSoundService().play(player, SoundCue.FAILURE);
            return true;
        }

        Optional<ClusterPlayerStateStore.DeathLocation> death =
                stateStore.readDeath(player.getUniqueId(), current);
        if (death.isEmpty()
                || death.get().cluster() != current
                || System.currentTimeMillis() - death.get().savedAt()
                > BACK_WINDOW_MILLIS) {
            stateStore.clearDeath(player.getUniqueId(), current);
            player.sendMessage("§cBạn không có điểm chết hợp lệ trong 5 phút gần nhất.");
            plugin.getSoundService().play(player, SoundCue.FAILURE);
            return true;
        }

        Location destination = death.get().location();
        if (!isWorldAllowed(current, destination.getWorld())) {
            destination = getSpawnLocation(current);
        }

        TeleportListener teleport = plugin.getFeature(TeleportListener.class);
        if (teleport == null || teleport.getCountdownService() == null) {
            player.sendMessage("§cHệ thống dịch chuyển chưa sẵn sàng.");
            return true;
        }
        teleport.getCountdownService().start(
                player,
                destination,
                "điểm chết gần nhất"
        );
        return true;
    }

    public void openSelection(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        selectionPending.add(player.getUniqueId());
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline() && selectionPending.contains(player.getUniqueId())) {
                showSelectionMenu(player);
            }
        });
    }

    private void showSelectionMenu(Player player) {
        ClusterSelectionHolder holder = new ClusterSelectionHolder(
                player.getUniqueId()
        );
        Inventory inventory = Bukkit.createInventory(
                holder,
                27,
                SELECTION_TITLE
        );
        holder.inventory = inventory;

        ItemStack filler = createItem(
                Material.GRAY_STAINED_GLASS_PANE,
                " ",
                List.of()
        );
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            inventory.setItem(slot, filler.clone());
        }

        inventory.setItem(
                11,
                createItem(
                        Material.GOLD_INGOT,
                        "§6§lPS-ECO",
                        List.of(
                                "§7Cụm kinh tế PS-SMP.",
                                "§7Túi đồ, nhà, Ender Chest và vị trí riêng.",
                                "",
                                "§eNhấn để vào PS-Eco."
                        )
                )
        );
        inventory.setItem(
                15,
                createItem(
                        Material.GRASS_BLOCK,
                        "§a§lPS-SURVIVAL",
                        List.of(
                                "§7Cụm sinh tồn độc lập (Chill cũ).",
                                "§7Không dùng chung vật phẩm với Eco.",
                                "§7Có Overworld, Nether và The End riêng.",
                                "",
                                "§eNhấn để vào PS-Survival."
                        )
                )
        );

        player.openInventory(inventory);
        plugin.getSoundService().play(player, SoundCue.GUI_OPEN);
    }

    private void selectCluster(Player player, ClusterId cluster) {
        UUID playerId = player.getUniqueId();
        selectionPending.remove(playerId);
        activeClusters.put(playerId, cluster);

        Optional<Location> savedLocation = stateStore.load(player, cluster);
        Location destination = savedLocation
                .filter(location -> isWorldAllowed(cluster, location.getWorld()))
                .orElseGet(() -> getSpawnLocation(cluster));

        if (savedLocation.isPresent()
                && !isWorldAllowed(cluster, savedLocation.get().getWorld())) {
            player.sendMessage(
                    "§eVị trí cũ không còn hợp lệ trong cụm này. Bạn được đưa về Spawn."
            );
        }

        stateStore.saveLastCluster(playerId, cluster);
        player.closeInventory();
        boolean teleported = player.teleport(destination);
        if (!teleported) {
            player.teleport(getSpawnLocation(cluster));
            destination = getSpawnLocation(cluster);
        }
        if (cluster == ClusterId.SURVIVAL
                && survivalSpawnUnlocked
                && roles.isOwner(player)
                && destination.getWorld().getUID().equals(
                        worlds.get(ClusterId.SURVIVAL).spawnWorld().getUID()
                )) {
            previousSurvivalSpawnModes.putIfAbsent(
                    playerId,
                    player.getGameMode()
            );
            player.setGameMode(GameMode.CREATIVE);
        }

        player.sendMessage(
                "§aBạn đã vào cụm §f" + cluster.serverName() + "§a."
        );
        plugin.getSoundService().play(player, SoundCue.SUCCESS);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        UUID playerId = player.getUniqueId();

        // Import vanilla player data once, before the player has a cluster
        // snapshot. Thereafter the cluster snapshot is authoritative; this
        // prevents Auth Lobby's intentionally empty inventory from overwriting it.
        if (player.hasPlayedBefore()) {
            Optional<ClusterId> actualCluster = clusterForWorld(player.getWorld());
            if (actualCluster.isPresent()) {
                ClusterId actual = actualCluster.get();
                if (!stateStore.hasState(playerId, actual)) {
                    stateStore.save(player, actual);
                }
            } else if (!isAuthWorld(player.getWorld())) {
                ClusterId previousCluster = stateStore.readLastCluster(playerId)
                        .orElse(ClusterId.ECO);
                if (!stateStore.hasState(playerId, previousCluster)) {
                    stateStore.save(player, previousCluster);
                }
            }
        }

        stateStore.clearPlayerState(player);
        activeClusters.remove(playerId);
        selectionPending.remove(playerId);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        UUID playerId = player.getUniqueId();
        restoreTemporarySpawnMode(player);
        ClusterId cluster = activeClusters.get(playerId);
        if (cluster != null && !isDuelWorld(player.getWorld())) {
            stateStore.save(player, cluster);
        }
        activeClusters.remove(playerId);
        selectionPending.remove(playerId);
    }

    /** Returns void falls to the saved Survival spawn and blocks leaving its 300×64×300 work area. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSurvivalSpawnMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        Location to = event.getTo();
        if (to == null || to.getWorld() == null
                || !isSurvivalSpawn(to.getWorld())) {
            return;
        }
        Location spawn = getSpawnLocation(ClusterId.SURVIVAL);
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

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        UUID playerId = event.getPlayer().getUniqueId();
        if (activeClusters.containsKey(playerId)) {
            return;
        }
        Location to = event.getTo();
        if (to != null && (event.getFrom().getBlockX() != to.getBlockX()
                || event.getFrom().getBlockY() != to.getBlockY()
                || event.getFrom().getBlockZ() != to.getBlockZ())) {
            event.setTo(event.getFrom());
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder()
                instanceof ClusterSelectionHolder holder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)
                || !holder.playerId.equals(player.getUniqueId())
                || event.getClickedInventory() != event.getView().getTopInventory()) {
            return;
        }

        ClusterId selected = switch (event.getRawSlot()) {
            case 11 -> ClusterId.ECO;
            case 15 -> ClusterId.SURVIVAL;
            default -> null;
        };
        if (selected != null) {
            selectCluster(player, selected);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder()
                instanceof ClusterSelectionHolder) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInventoryClose(InventoryCloseEvent event) {
        if (!(event.getView().getTopInventory().getHolder()
                instanceof ClusterSelectionHolder holder)) {
            return;
        }
        if (!(event.getPlayer() instanceof Player player)
                || !selectionPending.contains(player.getUniqueId())
                || !holder.playerId.equals(player.getUniqueId())) {
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline() && selectionPending.contains(player.getUniqueId())) {
                showSelectionMenu(player);
            }
        });
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        String label = commandLabel(event.getMessage());

        if (ALWAYS_BLOCKED_COMMANDS.contains(label)) {
            event.setCancelled(true);
            player.sendMessage("§cLệnh này đã bị khóa trên PS-SMP.");
            return;
        }

        if (selectionPending.contains(player.getUniqueId())
                || !activeClusters.containsKey(player.getUniqueId())) {
            event.setCancelled(true);
            player.sendMessage("§eBạn phải chọn cụm trước khi sử dụng lệnh.");
            return;
        }

        ClusterId cluster = activeClusters.get(player.getUniqueId());
        if (cluster == ClusterId.SURVIVAL
                && !SURVIVAL_COMMANDS.contains(label)) {
            event.setCancelled(true);
            player.sendMessage("§cLệnh này không được phép trong cụm PS-Survival.");
        }
    }

    @EventHandler
    public void onCommandSend(PlayerCommandSendEvent event) {
        UUID playerId = event.getPlayer().getUniqueId();
        ClusterId cluster = activeClusters.get(playerId);

        event.getCommands().removeIf(command -> {
            String label = normalizeCommandName(command);
            if (ALWAYS_BLOCKED_COMMANDS.contains(label)) {
                return true;
            }
            if (selectionPending.contains(playerId) || cluster == null) {
                return true;
            }
            return cluster == ClusterId.SURVIVAL
                    && !SURVIVAL_COMMANDS.contains(label);
        });
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPortal(PlayerPortalEvent event) {
        routeTeleport(event, true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        if (event instanceof PlayerPortalEvent) {
            return;
        }
        routeTeleport(event, false);
    }

    private void routeTeleport(PlayerTeleportEvent event, boolean portal) {
        Player player = event.getPlayer();
        UUID playerId = player.getUniqueId();
        Location destination = event.getTo();
        World destinationWorld = destination == null ? null : destination.getWorld();

        if (destinationWorld == null) {
            event.setCancelled(true);
            return;
        }

        if (isAuthWorld(destinationWorld)
                && !activeClusters.containsKey(playerId)) {
            return;
        }

        ClusterId cluster = activeClusters.get(playerId);
        if (cluster == null || selectionPending.contains(playerId)) {
            event.setCancelled(true);
            return;
        }

        // DuelFeatureModule marks its own arena entry/exit and recovery
        // teleports as PLUGIN teleports. Do not rewrite those destinations.
        if (cluster == ClusterId.ECO
                && event.getCause() == PlayerTeleportEvent.TeleportCause.PLUGIN
                && isDuelWorld(destinationWorld)) {
            return;
        }

        if (portal && event instanceof PlayerPortalEvent portalEvent) {
            Location portalDestination = resolvePortalDestination(
                    player,
                    cluster,
                    portalEvent
            );
            if (portalDestination == null) {
                event.setCancelled(true);
                player.sendMessage("§cThe End hoặc chiều không gian này đang bị tắt.");
                return;
            }
            event.setTo(portalDestination);
            destinationWorld = portalDestination.getWorld();
        }

        if (!isWorldAllowed(cluster, destinationWorld)) {
            event.setTo(getSpawnLocation(cluster));
            player.sendMessage(
                    "§cThế giới cũ hoặc thế giới thuộc cụm khác không còn truy cập được. "
                            + "Đã đưa bạn về Spawn cụm " + cluster.displayName() + "."
            );
        }
    }

    private Location resolvePortalDestination(
            Player player,
            ClusterId cluster,
            PlayerPortalEvent event
    ) {
        ClusterWorlds clusterWorlds = worlds.get(cluster);
        World from = event.getFrom().getWorld();
        if (from == null) {
            return null;
        }

        if (event.getCause() == PlayerTeleportEvent.TeleportCause.END_PORTAL) {
            if (from.getEnvironment() == World.Environment.THE_END) {
                return clusterWorlds.overworld().getSpawnLocation();
            }
            World end = endWorldService.getCurrentWorld(cluster);
            if (end == null) {
                return null;
            }
            ensureEndArrivalPlatform(end);
            return new Location(end, 0.5, Math.max(65, end.getSeaLevel()), 0.5);
        }

        if (event.getCause() == PlayerTeleportEvent.TeleportCause.NETHER_PORTAL) {
            Location fromLocation = event.getFrom();
            if (from.getEnvironment() == World.Environment.NETHER) {
                double x = fromLocation.getX() * 8.0;
                double z = fromLocation.getZ() * 8.0;
                return new Location(
                        clusterWorlds.overworld(),
                        x,
                        Math.max(clusterWorlds.overworld().getMinHeight() + 2,
                                Math.min(clusterWorlds.overworld().getMaxHeight() - 2,
                                        fromLocation.getY())),
                        z,
                        fromLocation.getYaw(),
                        fromLocation.getPitch()
                );
            }
            double x = fromLocation.getX() / 8.0;
            double z = fromLocation.getZ() / 8.0;
            return new Location(
                    clusterWorlds.nether(),
                    x,
                    Math.max(clusterWorlds.nether().getMinHeight() + 2,
                            Math.min(clusterWorlds.nether().getMaxHeight() - 2,
                                    fromLocation.getY())),
                    z,
                    fromLocation.getYaw(),
                    fromLocation.getPitch()
            );
        }

        return event.getTo();
    }

    private void ensureEndArrivalPlatform(World world) {
        int y = Math.max(64, world.getSeaLevel());
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                world.getBlockAt(x, y - 1, z).setType(Material.OBSIDIAN, false);
                world.getBlockAt(x, y, z).setType(Material.AIR, false);
                world.getBlockAt(x, y + 1, z).setType(Material.AIR, false);
            }
        }
        world.setSpawnLocation(0, y, 0);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent event) {
        ClusterId cluster = activeClusters.get(event.getEntity().getUniqueId());
        if (cluster == null) {
            return;
        }

        Player player = event.getEntity();
        if (isDuelWorld(player.getWorld())
                || !isWorldAllowed(cluster, player.getWorld())) {
            stateStore.clearDeath(player.getUniqueId(), cluster);
            return;
        }

        stateStore.saveDeath(
                player.getUniqueId(),
                cluster,
                player.getLocation()
        );
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onCombatLogDeath(CombatLogDeathEvent event) {
        UUID playerId = event.getVictimId();
        ClusterId cluster = activeClusters.get(playerId);
        Location deathLocation = event.getDeathLocation();
        if (cluster != ClusterId.SURVIVAL
                || deathLocation == null
                || deathLocation.getWorld() == null
                || isDuelWorld(deathLocation.getWorld())
                || !isWorldAllowed(cluster, deathLocation.getWorld())) {
            return;
        }
        stateStore.saveDeath(playerId, cluster, deathLocation);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onRespawn(PlayerRespawnEvent event) {
        ClusterId cluster = activeClusters.get(event.getPlayer().getUniqueId());
        if (cluster == null) {
            return;
        }
        if (!isWorldAllowed(cluster, event.getRespawnLocation().getWorld())) {
            event.setRespawnLocation(getSpawnLocation(cluster));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSurvivalSpawnBreak(BlockBreakEvent event) {
        if (isSurvivalSpawn(event.getBlock().getWorld())
                && !(survivalSpawnUnlocked && roles.isOwner(event.getPlayer()))) {
            event.setCancelled(true);
            event.getPlayer().sendMessage("§cSpawn Survival đang khóa xây dựng.");
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSurvivalSpawnPlace(BlockPlaceEvent event) {
        if (isSurvivalSpawn(event.getBlock().getWorld())
                && !(survivalSpawnUnlocked && roles.isOwner(event.getPlayer()))) {
            event.setCancelled(true);
            event.getPlayer().sendMessage("§cSpawn Survival đang khóa xây dựng.");
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSurvivalSpawnInteract(org.bukkit.event.player.PlayerInteractEvent event) {
        if (event.getClickedBlock() != null
                && isSurvivalSpawn(event.getClickedBlock().getWorld())
                && !(survivalSpawnUnlocked && roles.isOwner(event.getPlayer()))
                && event.getClickedBlock().getType().isInteractable()) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityDamage(EntityDamageEvent event) {
        Entity victim = event.getEntity();
        if (isSurvivalSpawn(victim.getWorld())) {
            event.setCancelled(true);
        }
    }

    /**
     * Saves the current cluster snapshot before restoring the destination cluster.
     * Must only be called after the five-second mode countdown has completed.
     */
    public boolean switchCluster(Player player, ClusterId destination) {
        if (player == null || !player.isOnline() || destination == null) {
            return false;
        }

        AdminToolBuildingFeatureModule building =
                plugin.getFeature(AdminToolBuildingFeatureModule.class);
        if (building != null && building.getEditor().isBuildModeActive(player)) {
            player.sendMessage(
                    "§cHãy dùng /lockspawn để khóa Spawn và khôi phục túi đồ trước khi chuyển cụm."
            );
            return false;
        }

        ClusterId current = activeClusters.get(player.getUniqueId());
        if (current == null || current == destination) {
            return false;
        }
        if (!isWorldAllowed(current, player.getWorld())) {
            player.sendMessage("§cVị trí hiện tại không thuộc cụm đang chọn; không thể chuyển cụm an toàn.");
            return false;
        }

        try {
            restoreTemporarySpawnMode(player);
            saveClusterState(player, current);
            selectCluster(player, destination);
            return activeClusters.get(player.getUniqueId()) == destination;
        } catch (RuntimeException exception) {
            activeClusters.put(player.getUniqueId(), current);
            try {
                Optional<Location> previousLocation = stateStore.load(player, current);
                Location restoreLocation = previousLocation
                        .filter(location -> isWorldAllowed(current, location.getWorld()))
                        .orElseGet(() -> getSpawnLocation(current));
                stateStore.saveLastCluster(player.getUniqueId(), current);
                player.teleport(restoreLocation);
            } catch (RuntimeException restoreException) {
                exception.addSuppressed(restoreException);
                plugin.getLogger().severe(
                        "Could not restore cluster snapshot after failed mode switch for "
                                + player.getName() + ": " + restoreException.getMessage()
                );
            }
            plugin.getLogger().warning(
                    "Could not switch " + player.getName() + " from "
                            + current.key() + " to " + destination.key()
                            + ": " + exception.getMessage()
            );
            player.sendMessage("§cKhông thể chuyển cụm. Đã thử khôi phục trạng thái cụm hiện tại.");
            return false;
        }
    }

    public Optional<ClusterId> getCluster(Player player) {
        return player == null
                ? Optional.empty()
                : Optional.ofNullable(activeClusters.get(player.getUniqueId()));
    }

    public Optional<ClusterId> getCluster(UUID playerId) {
        return Optional.ofNullable(activeClusters.get(playerId));
    }

    public boolean isSurvival(UUID playerId) {
        return activeClusters.get(playerId) == ClusterId.SURVIVAL;
    }

    public Location getSpawnLocation(Player player) {
        return getSpawnLocation(
                getCluster(player).orElse(ClusterId.ECO)
        );
    }

    public Location getSpawnLocation(ClusterId cluster) {
        Objects.requireNonNull(cluster, "cluster");
        AdminToolBuildingFeatureModule building =
                plugin.getFeature(AdminToolBuildingFeatureModule.class);
        if (building != null) {
            Location configured = building.getConfiguredSpawn(cluster);
            if (configured != null) {
                return configured;
            }
        }
        ClusterWorlds value = worlds.get(cluster);
        if (value == null) {
            throw new IllegalStateException("Cluster world is not initialized: " + cluster);
        }
        return value.spawn().clone();
    }

    public World getOverworld(ClusterId cluster) {
        return worlds.get(cluster).overworld();
    }

    public World getNether(ClusterId cluster) {
        return worlds.get(cluster).nether();
    }

    public World getSpawnWorld(ClusterId cluster) {
        return worlds.get(cluster).spawnWorld();
    }

    public boolean isSurvivalSpawnWorld(World world) {
        return isSurvivalSpawn(world);
    }

    public boolean isSurvivalSpawnUnlocked() {
        return survivalSpawnUnlocked;
    }

    public boolean isWorldAllowed(ClusterId cluster, World world) {
        if (cluster == null || world == null) {
            return false;
        }
        if (isAuthWorld(world)) {
            return false;
        }
        ClusterWorlds value = worlds.get(cluster);
        if (value == null) {
            return false;
        }
        if (world.getUID().equals(value.spawnWorld().getUID())
                || world.getUID().equals(value.overworld().getUID())
                || world.getUID().equals(value.nether().getUID())) {
            return true;
        }
        World end = endWorldService.getCurrentWorld(cluster);
        return end != null && world.getUID().equals(end.getUID());
    }

    private Optional<ClusterId> clusterForWorld(World world) {
        if (world == null) {
            return Optional.empty();
        }
        for (ClusterId cluster : ClusterId.values()) {
            if (isWorldAllowed(cluster, world)) {
                return Optional.of(cluster);
            }
        }
        return Optional.empty();
    }

    public boolean isAuthWorld(World world) {
        String authWorld = spawnData.getString("auth.world", "auth_lobby");
        return world != null && world.getName().equalsIgnoreCase(authWorld);
    }

    private boolean isSurvivalSpawn(World world) {
        return world != null
                && worlds.containsKey(ClusterId.SURVIVAL)
                && world.getUID().equals(
                        worlds.get(ClusterId.SURVIVAL).spawnWorld().getUID()
                );
    }

    private boolean isDuelWorld(World world) {
        return world != null
                && world.getName().toLowerCase(Locale.ROOT).startsWith("pscore_duel_");
    }

    private boolean isInCombat(Player player) {
        CombatTagListener combat = plugin.getFeature(CombatTagListener.class);
        return combat != null
                && combat.getCombatTagService().isTagged(player.getUniqueId());
    }

    private String commandLabel(String command) {
        if (command == null) {
            return "";
        }
        String normalized = command.trim();
        if (normalized.startsWith("/")) {
            normalized = normalized.substring(1);
        }
        int space = normalized.indexOf(' ');
        if (space >= 0) {
            normalized = normalized.substring(0, space);
        }
        return normalizeCommandName(normalized);
    }

    private String normalizeCommandName(String command) {
        if (command == null) {
            return "";
        }
        String normalized = command.toLowerCase(Locale.ROOT).trim();
        int colon = normalized.lastIndexOf(':');
        if (colon >= 0 && colon + 1 < normalized.length()) {
            normalized = normalized.substring(colon + 1);
        }
        return normalized.startsWith("/")
                ? normalized.substring(1)
                : normalized;
    }

    private ItemStack createItem(Material material, String name, List<String> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            meta.setLore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    @Override
    public void disable() {
        if (autosaveTask != null) {
            autosaveTask.cancel();
            autosaveTask = null;
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            restoreTemporarySpawnMode(player);
            ClusterId cluster = activeClusters.get(player.getUniqueId());
            if (cluster != null && !isDuelWorld(player.getWorld())) {
                try {
                    stateStore.save(player, cluster);
                } catch (RuntimeException exception) {
                    plugin.getLogger().severe(
                            "Could not save " + cluster.key()
                                    + " state for " + player.getName()
                                    + ": " + exception.getMessage()
                    );
                }
            }
        }
        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : world.getEntities()) {
                if (entity instanceof TextDisplay display
                        && display.getScoreboardTags().contains(AUTH_TEXT_TAG)) {
                    display.remove();
                }
            }
        }
        activeClusters.clear();
        selectionPending.clear();
        previousSurvivalSpawnModes.clear();
        worlds.clear();
        plugin = null;
    }

    private void createAuthWelcomeDisplay() {
        if (!spawnData.getBoolean("auth.text-display.enabled", true)) {
            return;
        }
        String worldName = spawnData.getString("auth.world", "auth_lobby");
        World world = Bukkit.getWorld(worldName);
        if (world == null) {
            return;
        }

        for (Entity entity : world.getEntities()) {
            if (entity instanceof TextDisplay display
                    && display.getScoreboardTags().contains(AUTH_TEXT_TAG)) {
                display.remove();
            }
        }

        Location location = new Location(
                world,
                spawnData.getDouble("auth.text-display.x", 0.5),
                spawnData.getDouble("auth.text-display.y", 104.0),
                spawnData.getDouble("auth.text-display.z", 4.5)
        );

        TextDisplay display = world.spawn(location, TextDisplay.class);
        display.addScoreboardTag(AUTH_TEXT_TAG);
        display.setText(
                "§b§lPHUTSMILE SMP\n"
                        + "§fĐăng nhập hoặc đăng ký để tiếp tục\n"
                        + "§7Sau khi xác thực, chọn §6PS-ECO §7hoặc §aPS-SURVIVAL"
        );
        display.setAlignment(TextDisplay.TextAlignment.CENTER);
        display.setBillboard(org.bukkit.entity.Display.Billboard.CENTER);
        display.setSeeThrough(false);
        display.setShadowed(true);
    }

    private record ClusterWorlds(
            World spawnWorld,
            Location spawn,
            World overworld,
            World nether
    ) {
        private ClusterWorlds {
            Objects.requireNonNull(spawnWorld);
            Objects.requireNonNull(spawn);
            Objects.requireNonNull(overworld);
            Objects.requireNonNull(nether);
        }
    }

    private static final class ClusterSelectionHolder implements InventoryHolder {
        private final UUID playerId;
        private Inventory inventory;

        private ClusterSelectionHolder(UUID playerId) {
            this.playerId = playerId;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }
}
