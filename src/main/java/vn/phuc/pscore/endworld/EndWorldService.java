package vn.phuc.pscore.endworld;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.entity.Player;
import org.bukkit.configuration.file.YamlConfiguration;
import vn.phuc.pscore.PSCore;

import java.io.File;
import java.io.IOException;
import java.util.Objects;

/** Owns the dedicated End world and its persistent enable setting. */
public final class EndWorldService {

    private final PSCore plugin;
    private final File file;

    private YamlConfiguration data;
    private World world;
    private boolean enabled;

    public EndWorldService(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.file = new File(plugin.getDataFolder(), "end-world.yml");
    }

    public void initialize() {
        if (!file.exists()) {
            plugin.saveResource("end-world.yml", false);
        }

        data = YamlConfiguration.loadConfiguration(file);
        enabled = data.getBoolean("enabled", true);

        String worldName = data.getString(
                "world",
                "world_the_end"
        );

        if (worldName == null || worldName.isBlank()) {
            throw new IllegalStateException(
                    "end-world.yml: world cannot be empty."
            );
        }

        world = Bukkit.getWorld(worldName);

        if (world == null && enabled) {
            world = new WorldCreator(worldName)
                    .environment(World.Environment.THE_END)
                    .createWorld();
        }

        if (enabled && world == null) {
            throw new IllegalStateException(
                    "Could not create or load End world: " + worldName
            );
        }

        if (world != null
                && world.getEnvironment() != World.Environment.THE_END) {
            throw new IllegalStateException(
                    "Configured End world has the wrong environment: "
                            + worldName
            );
        }

        if (world != null) {
            configureBorder();
        }
    }

    private void configureBorder() {
        world.getWorldBorder().setCenter(0.0, 0.0);

        double size = Math.max(
                1_000.0,
                data.getDouble("world-border-size", 50_000.0)
        );

        world.getWorldBorder().setSize(
                Math.min(100_000.0, size)
        );
    }

    public World getCurrentWorld() {
        return enabled ? world : null;
    }

    public World getLoadedWorld() {
        return world;
    }

    public boolean isEnabled() {
        return enabled;
    }

    /**
     * Toggles End access without unloading or deleting the world.
     * Players in the End are returned to the primary Overworld spawn
     * before it is disabled.
     */
    public boolean setEnabled(boolean enabled) {
        if (this.enabled == enabled) {
            return true;
        }

        if (enabled) {
            if (world == null) {
                String worldName = data.getString(
                        "world",
                        "world_the_end"
                );

                world = Bukkit.getWorld(worldName);

                if (world == null) {
                    world = new WorldCreator(worldName)
                            .environment(World.Environment.THE_END)
                            .createWorld();
                }
            }

            if (world == null
                    || world.getEnvironment() != World.Environment.THE_END) {
                return false;
            }

            this.enabled = true;
            configureBorder();
            saveEnabled();
            return true;
        }

        World fallback = Bukkit.getWorld("world");

        if (fallback == null) {
            return false;
        }

        Location destination = fallback.getSpawnLocation();

        for (Player player : Bukkit.getOnlinePlayers()) {
            if (world != null
                    && player.getWorld().getUID().equals(world.getUID())) {
                player.teleport(destination);
            }
        }

        this.enabled = false;
        saveEnabled();
        return true;
    }

    private void saveEnabled() {
        data.set("enabled", enabled);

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
