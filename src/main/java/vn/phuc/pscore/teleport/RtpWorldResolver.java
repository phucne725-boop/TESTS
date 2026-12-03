package vn.phuc.pscore.teleport;

import org.bukkit.Bukkit;
import org.bukkit.World;
import vn.phuc.pscore.PSCore;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class RtpWorldResolver {

    private final PSCore plugin;

    public RtpWorldResolver(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin);
    }

    /**
     * Resolves all configured and currently loaded RTP worlds.
     */
    public List<World> resolve() {
        List<World> worlds = new ArrayList<>();

        addWorld(
                worlds,
                "overworld",
                World.Environment.NORMAL,
                "world"
        );

        addWorld(
                worlds,
                "nether",
                World.Environment.NETHER,
                "world_nether"
        );

        addWorld(
                worlds,
                "end",
                World.Environment.THE_END,
                "world_the_end"
        );

        return List.copyOf(worlds);
    }

    /**
     * Resolves one world selected by the player in the RTP menu.
     */
    public Optional<World> resolve(
            World.Environment environment
    ) {
        Objects.requireNonNull(environment);

        String key;
        String defaultName;

        switch (environment) {
            case NORMAL -> {
                key = "overworld";
                defaultName = "world";
            }
            case NETHER -> {
                key = "nether";
                defaultName = "world_nether";
            }
            case THE_END -> {
                key = "end";
                defaultName = "world_the_end";
            }
            default -> {
                return Optional.empty();
            }
        }

        List<World> matches = new ArrayList<>();
        addWorld(
                matches,
                key,
                environment,
                defaultName
        );

        return matches.stream().findFirst();
    }

    public double getSearchRadius(World world) {
        Objects.requireNonNull(world);

        String key = switch (world.getEnvironment()) {
            case NORMAL -> "overworld";
            case NETHER -> "nether";
            case THE_END -> "end";
            default -> "";
        };

        double borderRadius = Math.max(
                1.0,
                world.getWorldBorder().getSize() / 2.0 - 16.0
        );

        if (key.isEmpty()) {
            return borderRadius;
        }

        double configured = plugin.getConfig().getDouble(
                "teleport.rtp-worlds." + key + ".search-radius",
                borderRadius
        );

        if (!Double.isFinite(configured) || configured <= 0.0) {
            plugin.getLogger().warning(
                    "Invalid RTP search radius for " + key
                            + "; using the world border radius."
            );
            return borderRadius;
        }

        return Math.min(configured, borderRadius);
    }

    private void addWorld(
            List<World> result,
            String key,
            World.Environment expectedEnvironment,
            String defaultName
    ) {
        String configPath =
                "teleport.rtp-worlds." + key + ".world";

        String legacyPath =
                "teleport.rtp-worlds." + key;

        String worldName = plugin.getConfig().getString(
                configPath,
                plugin.getConfig().getString(
                        legacyPath,
                        defaultName
                )
        );

        if (worldName == null || worldName.isBlank()) {
            plugin.getLogger().warning(
                    "RTP world name is empty: " + configPath
            );
            return;
        }

        World world = Bukkit.getWorld(worldName.trim());

        if (world == null) {
            plugin.getLogger().warning(
                    "Configured RTP world is not loaded: " + worldName
            );
            return;
        }

        if (world.getEnvironment() != expectedEnvironment) {
            plugin.getLogger().warning(
                    "RTP world has the wrong environment: " + worldName
            );
            return;
        }

        if (result.stream().noneMatch(
                existing -> existing.getUID().equals(world.getUID())
        )) {
            result.add(world);
        }
    }
}
