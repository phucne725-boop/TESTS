package vn.phuc.pscore.teleport;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import vn.phuc.pscore.PSCore;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class RtpWorldResolver {

    private static final double BORDER_MARGIN = 16.0;

    private final PSCore plugin;

    public RtpWorldResolver(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin);
    }

    public List<World> resolve() {
        List<World> worlds = new ArrayList<>();

        addWorld(worlds, "overworld", World.Environment.NORMAL, "world");
        addWorld(worlds, "nether", World.Environment.NETHER, "world_nether");
        addWorld(worlds, "end", World.Environment.THE_END, "world_the_end");

        return List.copyOf(worlds);
    }

    public Optional<World> resolve(World.Environment environment) {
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
        addWorld(matches, key, environment, defaultName);

        return matches.stream().findFirst();
    }

    public Optional<World> resolveDeathWorld(
            World.Environment respawnEnvironment,
            boolean sameEnvironment
    ) {
        if (sameEnvironment && respawnEnvironment != null) {
            Optional<World> sameWorld = resolve(respawnEnvironment);

            if (sameWorld.isPresent()) {
                return sameWorld;
            }
        }

        Optional<World> overworld = resolve(World.Environment.NORMAL);

        if (overworld.isPresent()) {
            return overworld;
        }

        return resolve().stream().findFirst();
    }

    public double getSearchRadius(World world) {
        Objects.requireNonNull(world);

        String key = getEnvironmentKey(world.getEnvironment());

        if (key == null) {
            return 0.0;
        }

        double borderRadius = getUsableBorderRadius(world);

        double configured = plugin.getConfig().getDouble(
                "teleport.rtp-worlds." + key + ".search-radius",
                0.0
        );

        if (!Double.isFinite(configured) || configured < 0.0) {
            plugin.getLogger().warning(
                    "Invalid RTP search radius for " + key
                            + "; using the World Border."
            );
            return borderRadius;
        }

        if (configured == 0.0) {
            return borderRadius;
        }

        return Math.min(configured, borderRadius);
    }

    private double getUsableBorderRadius(World world) {
        WorldBorder border = world.getWorldBorder();

        return Math.max(
                0.0,
                border.getSize() / 2.0 - BORDER_MARGIN
        );
    }

    private String getEnvironmentKey(World.Environment environment) {
        return switch (environment) {
            case NORMAL -> "overworld";
            case NETHER -> "nether";
            case THE_END -> "end";
            default -> null;
        };
    }

    private void addWorld(
            List<World> result,
            String key,
            World.Environment expectedEnvironment,
            String defaultName
    ) {
        String configPath = "teleport.rtp-worlds." + key + ".world";

        String worldName = plugin.getConfig().getString(
                configPath,
                defaultName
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

        // Kích thước WorldBorder là chiều rộng đầy đủ của hình vuông.
        // Cả ba thế giới đều lấy tâm tại tọa độ (0, 0).
        double borderSize = switch (key) {
            case "overworld", "end" -> 50_000.0;
            case "nether" -> 6_250.0;
            default -> 0.0;
        };

        if (borderSize > 0.0) {
            WorldBorder border = world.getWorldBorder();

            if (Math.abs(border.getCenter().getX()) > 0.01
                    || Math.abs(border.getCenter().getZ()) > 0.01) {
                border.setCenter(0.0, 0.0);
            }

            if (Math.abs(border.getSize() - borderSize) > 0.01) {
                border.setSize(borderSize);
            }
        }

        boolean alreadyAdded = result.stream().anyMatch(
                existing -> existing.getUID().equals(world.getUID())
        );

        if (!alreadyAdded) {
            result.add(world);
        }
    }
    }
