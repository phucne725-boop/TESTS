package vn.phuc.pscore.cluster;

import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.plugin.Plugin;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** File-backed, atomic player state storage. It never opens or modifies pscore.db. */
public final class ClusterPlayerStateStore {

    private final Plugin plugin;
    private final Path root;

    public ClusterPlayerStateStore(Plugin plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.root = plugin.getDataFolder().toPath().resolve("cluster-state");
    }

    public void save(Player player, ClusterId cluster) {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(cluster, "cluster");

        YamlConfiguration yaml = new YamlConfiguration();
        Location location = player.getLocation();
        World world = location.getWorld();

        yaml.set("player", player.getUniqueId().toString());
        yaml.set("cluster", cluster.key());
        yaml.set("saved-at", System.currentTimeMillis());

        yaml.set("inventory.storage", Arrays.asList(player.getInventory().getStorageContents()));
        yaml.set("inventory.armor", Arrays.asList(player.getInventory().getArmorContents()));
        yaml.set("inventory.offhand", player.getInventory().getItemInOffHand());
        yaml.set("ender-chest", Arrays.asList(player.getEnderChest().getContents()));

        yaml.set("state.game-mode", player.getGameMode().name());
        yaml.set("state.health", player.getHealth());
        yaml.set("state.food", player.getFoodLevel());
        yaml.set("state.saturation", player.getSaturation());
        yaml.set("state.exhaustion", player.getExhaustion());
        yaml.set("state.level", player.getLevel());
        yaml.set("state.exp", player.getExp());
        yaml.set("state.fire-ticks", player.getFireTicks());
        yaml.set("state.allow-flight", player.getAllowFlight());
        yaml.set("state.flying", player.isFlying());

        yaml.set("location.world", world == null ? null : world.getName());
        yaml.set("location.x", location.getX());
        yaml.set("location.y", location.getY());
        yaml.set("location.z", location.getZ());
        yaml.set("location.yaw", location.getYaw());
        yaml.set("location.pitch", location.getPitch());

        List<Map<String, Object>> effects = new ArrayList<>();
        for (PotionEffect effect : player.getActivePotionEffects()) {
            effects.add(effect.serialize());
        }
        yaml.set("state.effects", effects);

        writeAtomic(stateFile(player.getUniqueId(), cluster), yaml);
        saveLastCluster(player.getUniqueId(), cluster);
    }

    public Optional<Location> load(Player player, ClusterId cluster) {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(cluster, "cluster");

        Path file = stateFile(player.getUniqueId(), cluster);
        if (!Files.isRegularFile(file)) {
            clearPlayerState(player);
            saveLastCluster(player.getUniqueId(), cluster);
            return Optional.empty();
        }

        YamlConfiguration yaml = read(file);
        restoreInventory(player, yaml);
        restoreEnderChest(player, yaml);
        restoreState(player, yaml);
        saveLastCluster(player.getUniqueId(), cluster);

        String worldName = yaml.getString("location.world", "");
        World world = worldName.isBlank()
                ? null
                : org.bukkit.Bukkit.getWorld(worldName);

        if (world == null
                || !Double.isFinite(yaml.getDouble("location.x"))
                || !Double.isFinite(yaml.getDouble("location.y"))
                || !Double.isFinite(yaml.getDouble("location.z"))) {
            return Optional.empty();
        }

        return Optional.of(new Location(
                world,
                yaml.getDouble("location.x"),
                yaml.getDouble("location.y"),
                yaml.getDouble("location.z"),
                (float) yaml.getDouble("location.yaw"),
                (float) yaml.getDouble("location.pitch")
        ));
    }

    public boolean hasState(UUID playerId, ClusterId cluster) {
        return Files.isRegularFile(stateFile(playerId, cluster));
    }

    public Optional<ClusterId> readLastCluster(UUID playerId) {
        Path file = metadataFile(playerId);
        if (!Files.isRegularFile(file)) {
            return Optional.empty();
        }

        YamlConfiguration yaml = read(file);
        return Optional.ofNullable(
                ClusterId.fromKey(yaml.getString("last-cluster"))
        );
    }

    public void saveLastCluster(UUID playerId, ClusterId cluster) {
        YamlConfiguration yaml = new YamlConfiguration();
        Path existing = metadataFile(playerId);
        if (Files.isRegularFile(existing)) {
            yaml = read(existing);
        }
        yaml.set("last-cluster", cluster.key());
        yaml.set("updated-at", System.currentTimeMillis());
        writeAtomic(existing, yaml);
    }

    public void saveDeath(UUID playerId, ClusterId cluster, Location location) {
        if (location == null || location.getWorld() == null) {
            return;
        }
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("cluster", cluster.key());
        yaml.set("world", location.getWorld().getName());
        yaml.set("x", location.getX());
        yaml.set("y", location.getY());
        yaml.set("z", location.getZ());
        yaml.set("yaw", location.getYaw());
        yaml.set("pitch", location.getPitch());
        yaml.set("saved-at", System.currentTimeMillis());
        writeAtomic(deathFile(playerId, cluster), yaml);
    }

    public Optional<DeathLocation> readDeath(UUID playerId, ClusterId cluster) {
        Objects.requireNonNull(cluster, "cluster");
        Path file = deathFile(playerId, cluster);
        if (!Files.isRegularFile(file)) {
            return Optional.empty();
        }

        YamlConfiguration yaml = read(file);
        String worldName = yaml.getString("world", "");
        World world = worldName.isBlank()
                ? null
                : org.bukkit.Bukkit.getWorld(worldName);
        if (world == null) {
            return Optional.empty();
        }

        return Optional.of(new DeathLocation(
                ClusterId.fromKey(yaml.getString("cluster")),
                new Location(
                        world,
                        yaml.getDouble("x"),
                        yaml.getDouble("y"),
                        yaml.getDouble("z"),
                        (float) yaml.getDouble("yaw"),
                        (float) yaml.getDouble("pitch")
                ),
                yaml.getLong("saved-at", 0L)
        ));
    }

    public void clearDeath(UUID playerId, ClusterId cluster) {
        Objects.requireNonNull(cluster, "cluster");
        try {
            Files.deleteIfExists(deathFile(playerId, cluster));
        } catch (IOException exception) {
            plugin.getLogger().warning(
                    "Could not clear last-death data for " + playerId
                            + ": " + exception.getMessage()
            );
        }
    }

    public void clearPlayerState(Player player) {
        player.getInventory().clear();
        player.getInventory().setStorageContents(new ItemStack[36]);
        player.getInventory().setArmorContents(new ItemStack[4]);
        player.getInventory().setItemInOffHand(null);
        player.getEnderChest().clear();

        player.setLevel(0);
        player.setExp(0.0f);
        player.setFoodLevel(20);
        player.setSaturation(20.0f);
        player.setExhaustion(0.0f);
        player.setFireTicks(0);
        player.setFallDistance(0.0f);

        for (PotionEffect effect : new ArrayList<>(player.getActivePotionEffects())) {
            player.removePotionEffect(effect.getType());
        }
        player.setGameMode(GameMode.SURVIVAL);
        player.setAllowFlight(false);
        player.setFlying(false);
        player.setHealth(player.getMaxHealth());
    }

    private void restoreInventory(Player player, YamlConfiguration yaml) {
        player.getInventory().setStorageContents(
                readItems(yaml.getList("inventory.storage"), 36)
        );
        player.getInventory().setArmorContents(
                readItems(yaml.getList("inventory.armor"), 4)
        );
        player.getInventory().setItemInOffHand(
                yaml.getItemStack("inventory.offhand")
        );
    }

    private void restoreEnderChest(Player player, YamlConfiguration yaml) {
        player.getEnderChest().setContents(
                readItems(yaml.getList("ender-chest"), 27)
        );
    }

    private void restoreState(Player player, YamlConfiguration yaml) {
        String gameMode = yaml.getString("state.game-mode", GameMode.SURVIVAL.name());
        try {
            player.setGameMode(GameMode.valueOf(gameMode));
        } catch (IllegalArgumentException exception) {
            player.setGameMode(GameMode.SURVIVAL);
        }

        player.setFoodLevel(Math.max(0, Math.min(20, yaml.getInt("state.food", 20))));
        player.setSaturation(Math.max(0.0f, (float) yaml.getDouble("state.saturation", 20.0)));
        player.setExhaustion(Math.max(0.0f, (float) yaml.getDouble("state.exhaustion", 0.0)));
        player.setLevel(Math.max(0, yaml.getInt("state.level", 0)));
        player.setExp(Math.max(0.0f, Math.min(1.0f, (float) yaml.getDouble("state.exp", 0.0))));
        player.setFireTicks(Math.max(0, yaml.getInt("state.fire-ticks", 0)));

        boolean allowFlight = yaml.getBoolean("state.allow-flight", false);
        player.setAllowFlight(allowFlight);
        player.setFlying(allowFlight && yaml.getBoolean("state.flying", false));

        for (PotionEffect active : new ArrayList<>(player.getActivePotionEffects())) {
            player.removePotionEffect(active.getType());
        }
        for (Map<?, ?> rawEffect : yaml.getMapList("state.effects")) {
            try {
                Map<String, Object> serialized = new HashMap<>();
                for (Map.Entry<?, ?> entry : rawEffect.entrySet()) {
                    if (entry.getKey() instanceof String key) {
                        serialized.put(key, entry.getValue());
                    }
                }
                player.addPotionEffect(new PotionEffect(serialized), true);
            } catch (RuntimeException exception) {
                plugin.getLogger().warning(
                        "Skipping an invalid saved potion effect for "
                                + player.getUniqueId()
                );
            }
        }

        double maxHealth = player.getMaxHealth();
        double health = yaml.getDouble("state.health", maxHealth);
        player.setHealth(Math.max(1.0, Math.min(maxHealth, health)));
        player.setFallDistance(0.0f);
    }

    private ItemStack[] readItems(List<?> values, int size) {
        ItemStack[] contents = new ItemStack[size];
        if (values == null) {
            return contents;
        }
        for (int index = 0; index < Math.min(size, values.size()); index++) {
            Object value = values.get(index);
            if (value instanceof ItemStack item) {
                contents[index] = item;
            }
        }
        return contents;
    }

    private YamlConfiguration read(Path file) {
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(file.toFile());
            return yaml;
        } catch (IOException | InvalidConfigurationException exception) {
            throw new IllegalStateException(
                    "Could not read cluster state file " + file + ".",
                    exception
            );
        }
    }

    private void writeAtomic(Path file, YamlConfiguration yaml) {
        try {
            Files.createDirectories(file.getParent());
            Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(temporary, yaml.saveToString(), StandardCharsets.UTF_8);
            try {
                Files.move(
                        temporary,
                        file,
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING
                );
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(
                        temporary,
                        file,
                        StandardCopyOption.REPLACE_EXISTING
                );
            }
        } catch (IOException exception) {
            throw new IllegalStateException(
                    "Could not safely save cluster state file " + file + ".",
                    exception
            );
        }
    }

    private Path stateFile(UUID playerId, ClusterId cluster) {
        return root.resolve(playerId.toString()).resolve(cluster.key() + ".yml");
    }

    private Path metadataFile(UUID playerId) {
        return root.resolve(playerId.toString()).resolve("player.yml");
    }

    private Path deathFile(UUID playerId, ClusterId cluster) {
        return root.resolve(playerId.toString())
                .resolve("last-death-" + cluster.key() + ".yml");
    }

    public record DeathLocation(ClusterId cluster, Location location, long savedAt) {
        public DeathLocation {
            Objects.requireNonNull(location, "location");
        }
    }
                               }
