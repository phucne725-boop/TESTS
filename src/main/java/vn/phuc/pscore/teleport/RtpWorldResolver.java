package vn.phuc.pscore.teleport;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.endworld.EndWorldFeatureModule;
import vn.phuc.pscore.endworld.EndWorldService;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class RtpWorldResolver {

    private static final double BORDER_MARGIN = 16.0;

    private final PSCore plugin;

    public RtpWorldResolver(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
    }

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

        // Only the current End generation is valid for RTP.
        activeEndWorld().ifPresent(
                world -> addResolved(worlds, world)
        );

        return List.copyOf(worlds);
    }

    public Optional<World> resolve(World.Environment environment) {
        Objects.requireNonNull(environment, "environment");

        return switch (environment) {
            case NORMAL -> configuredWorld(
                    "overworld",
                    World.Environment.NORMAL,
                    "world"
            );

            case NETHER -> configuredWorld(
                    "nether",
                    World.Environment.NETHER,
                    "world_nether"
            );

            case THE_END -> activeEndWorld();

            default -> Optional.empty();
        };
    }

    private Optional<World> activeEndWorld() {
        EndWorldFeatureModule module =
                plugin.getFeature(EndWorldFeatureModule.class);

        if (module == null) {
            return Optional.empty();
        }

        EndWorldService service = module.getService();
        World world = service.getCurrentWorld();

        if (world == null) {
            return Optional.empty();
        }

        applyBorder(world, "end");
        return Optional.of(world);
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

        Optional<World> overworld =
                resolve(World.Environment.NORMAL);

        if (overworld.isPresent()) {
            return overworld;
        }

        return resolve().stream().findFirst();
    }

    public double getSearchRadius(World world) {
        Objects.requireNonNull(world, "world");

        String key = getEnvironmentKey(world.getEnvironment());

        if (key == null) {
            return 0.0;
        }

        double borderRadius = getUsableBorderRadius(world);

        double configured = plugin.getConfig().getDouble(
                "teleport.rtp-worlds." + key + ".search-radius",
                plugin.getConfig().getDouble(
                        "kit.rtp-worlds." + key + ".search-radius",
                        0.0
                )
        );

        if (!Double.isFinite(configured) || configured < 0.0) {
            plugin.getLogger().warning(
                    "Invalid RTP search radius for " + key
                            + "; using the World Border."
            );
            return borderRadius;
        }

        return configured == 0.0
                ? borderRadius
                : Math.min(configured, borderRadius);
    }

    private Optional<World> configuredWorld(
            String key,
            World.Environment expected,
            String defaultName
    ) {
        List<World> matches = new ArrayList<>();

        addWorld(
                matches,
                key,
                expected,
                defaultName
        );

        return matches.stream().findFirst();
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
            World.Environment expected,
            String defaultName
    ) {
        String path = "teleport.rtp-worlds." + key + ".world";

        String name = plugin.getConfig().getString(
                path,
                plugin.getConfig().getString(
                        "kit.rtp-worlds." + key + ".world",
                        defaultName
                )
        );

        if (name == null || name.isBlank()) {
            plugin.getLogger().warning(
                    "RTP world name is empty: " + path
            );
            return;
        }

        World world = Bukkit.getWorld(name.trim());

        if (world == null) {
            plugin.getLogger().warning(
                    "Configured RTP world is not loaded: " + name
            );
            return;
        }

        if (world.getEnvironment() != expected) {
            plugin.getLogger().warning(
                    "RTP world has the wrong environment: " + name
            );
            return;
        }

        applyBorder(world, key);
        addResolved(result, world);
    }

    private void addResolved(
            List<World> result,
            World world
    ) {
        if (result.stream().noneMatch(
                existing -> existing.getUID().equals(world.getUID())
        )) {
            result.add(world);
        }
    }

    private void applyBorder(World world, String key) {
        double size = switch (key) {
            case "overworld", "end" -> 50_000.0;
            case "nether" -> 6_250.0;
            default -> 0.0;
        };

        if (size <= 0.0) {
            return;
        }

        WorldBorder border = world.getWorldBorder();

        if (Math.abs(border.getCenter().getX()) > 0.01
                || Math.abs(border.getCenter().getZ()) > 0.01) {
            border.setCenter(0.0, 0.0);
        }

        if (Math.abs(border.getSize() - size) > 0.01) {
            border.setSize(size);
        }
    }
                }
