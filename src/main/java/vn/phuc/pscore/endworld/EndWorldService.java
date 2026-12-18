package vn.phuc.pscore.endworld;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.cluster.ClusterId;
import vn.phuc.pscore.cluster.ClusterFeatureModule;

import java.io.File;
import java.io.IOException;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/** Manages two fresh and independent End worlds, one for each cluster. */
public final class EndWorldService {

    private final PSCore plugin;
    private final File file;
    private final Map<ClusterId, World> worlds =
            new EnumMap<>(ClusterId.class);
    private final Map<ClusterId, Boolean> enabled =
            new EnumMap<>(ClusterId.class);

    private YamlConfiguration data;

    public EndWorldService(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.file = new File(plugin.getDataFolder(), "end-world.yml");
    }

    public void initialize() {
        if (!file.exists()) {
            plugin.saveResource("end-world.yml", false);
        }
        data = YamlConfiguration.loadConfiguration(file);

        boolean changed = false;
        changed |= setDefault("eco.enabled", true);
        changed |= setDefault("eco.world", "ps_eco_the_end");
        changed |= setDefault("eco.world-border-size", 50_000.0);
        changed |= setDefault("survival.enabled", true);
        changed |= setDefault("survival.world", "ps_survival_the_end");
        changed |= setDefault("survival.world-border-size", 50_000.0);

        // Legacy `world: world_the_end` is intentionally not reused. Both
        // cluster End dimensions are new worlds with no imported legacy data.
        if (changed) {
            save();
        }

        for (ClusterId cluster : ClusterId.values()) {
            boolean isEnabled = data.getBoolean(cluster.key() + ".enabled", true);
            String worldName = data.getString(
                    cluster.key() + ".world",
                    cluster == ClusterId.ECO
                            ? "ps_eco_the_end"
                            : "ps_survival_the_end"
            );
            if (worldName == null || worldName.isBlank()) {
                throw new IllegalStateException(
                        "end-world.yml: " + cluster.key() + ".world cannot be empty."
                );
            }
            if (worldName.equalsIgnoreCase("world_the_end")) {
                throw new IllegalStateException(
                        "Legacy world_the_end cannot be used by either cluster. "
                                + "Configure a new End world name."
                );
            }

            enabled.put(cluster, isEnabled);
            World world = Bukkit.getWorld(worldName);
            if (world == null && isEnabled) {
                world = createWorld(worldName);
            }
            if (world != null && world.getEnvironment() != World.Environment.THE_END) {
                throw new IllegalStateException(
                        "Configured End world has the wrong environment: " + worldName
                );
            }
            if (isEnabled && world == null) {
                throw new IllegalStateException(
                        "Could not create or load End world: " + worldName
                );
            }
            if (world != null) {
                configureWorld(world, cluster);
                worlds.put(cluster, world);
            }
        }

        World eco = worlds.get(ClusterId.ECO);
        World survival = worlds.get(ClusterId.SURVIVAL);
        if (eco != null && survival != null
                && eco.getUID().equals(survival.getUID())) {
            throw new IllegalStateException(
                    "ECO and SURVIVAL must use two different End worlds."
            );
        }
    }

    private boolean setDefault(String path, Object value) {
        if (data.contains(path)) {
            return false;
        }
        data.set(path, value);
        return true;
    }

    private World createWorld(String worldName) {
        return new WorldCreator(worldName)
                .environment(World.Environment.THE_END)
                .createWorld();
    }

    private void configureWorld(World world, ClusterId cluster) {
        double size = Math.max(
                1_000.0,
                data.getDouble(cluster.key() + ".world-border-size", 50_000.0)
        );
        world.getWorldBorder().setCenter(0.0, 0.0);
        world.getWorldBorder().setSize(Math.min(100_000.0, size));
    }

    public World getCurrentWorld(ClusterId cluster) {
        if (cluster == null || !enabled.getOrDefault(cluster, false)) {
            return null;
        }
        return worlds.get(cluster);
    }

    /** Compatibility accessor: the old /info button referred to the Eco End. */
    public World getCurrentWorld() {
        return getCurrentWorld(ClusterId.ECO);
    }

    public World getLoadedWorld(ClusterId cluster) {
        return worlds.get(cluster);
    }

    public String getWorldName(ClusterId cluster) {
        if (cluster == null || data == null) {
            return "";
        }
        return data.getString(
                cluster.key() + ".world",
                cluster == ClusterId.ECO
                        ? "ps_eco_the_end"
                        : "ps_survival_the_end"
        );
    }

    public boolean isEnabled(ClusterId cluster) {
        return cluster != null && enabled.getOrDefault(cluster, false);
    }

    /** Compatibility accessor: the original single End toggle now controls Eco. */
    public boolean isEnabled() {
        return isEnabled(ClusterId.ECO);
    }

    public boolean setEnabled(ClusterId cluster, boolean shouldEnable) {
        if (cluster == null) {
            return false;
        }
        boolean current = enabled.getOrDefault(cluster, false);
        if (current == shouldEnable) {
            return true;
        }

        if (shouldEnable) {
            World world = worlds.get(cluster);
            if (world == null) {
                String name = data.getString(cluster.key() + ".world");
                world = Bukkit.getWorld(name);
                if (world == null) {
                    world = createWorld(name);
                }
            }
            if (world == null || world.getEnvironment() != World.Environment.THE_END) {
                return false;
            }
            worlds.put(cluster, world);
            enabled.put(cluster, true);
            configureWorld(world, cluster);
            saveEnabled(cluster, true);
            return true;
        }

        ClusterFeatureModule clusterModule =
                plugin.getFeature(ClusterFeatureModule.class);
        if (clusterModule == null) {
            return false;
        }

        Location fallback = clusterModule.getSpawnLocation(cluster);
        World world = worlds.get(cluster);
        if (world != null) {
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (player.getWorld().getUID().equals(world.getUID())) {
                    player.teleport(fallback);
                }
            }
        }
        enabled.put(cluster, false);
        saveEnabled(cluster, false);
        return true;
    }

    public boolean setEnabled(boolean shouldEnable) {
        return setEnabled(ClusterId.ECO, shouldEnable);
    }

    private void saveEnabled(ClusterId cluster, boolean value) {
        data.set(cluster.key() + ".enabled", value);
        save();
    }

    private void save() {
        try {
            data.save(file);
        } catch (IOException exception) {
            throw new IllegalStateException(
                    "Could not save end-world.yml.",
                    exception
            );
        }
    }
                          }
