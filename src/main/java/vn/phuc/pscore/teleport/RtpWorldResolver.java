package vn.phuc.pscore.teleport;

import org.bukkit.World;
import org.bukkit.entity.Player;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.cluster.ClusterFeatureModule;
import vn.phuc.pscore.cluster.ClusterId;
import vn.phuc.pscore.endworld.EndWorldFeatureModule;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Resolves RTP dimensions only inside the player's selected cluster. */
public final class RtpWorldResolver {

    private static final double BORDER_MARGIN = 16.0;

    private final PSCore plugin;

    public RtpWorldResolver(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
    }

    public List<World> resolve(Player player) {
        ClusterId cluster = currentCluster(player).orElse(null);
        if (cluster == null) {
            return List.of();
        }

        ClusterFeatureModule clusters = plugin.requireFeature(
                ClusterFeatureModule.class
        );
        List<World> result = new ArrayList<>();
        addResolved(result, clusters.getOverworld(cluster));
        addResolved(result, clusters.getNether(cluster));
        resolveEnd(cluster).ifPresent(world -> addResolved(result, world));
        return List.copyOf(result);
    }

    public Optional<World> resolve(
            Player player,
            World.Environment environment
    ) {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(environment, "environment");

        ClusterId cluster = currentCluster(player).orElse(null);
        if (cluster == null) {
            return Optional.empty();
        }

        ClusterFeatureModule clusters = plugin.requireFeature(
                ClusterFeatureModule.class
        );

        return switch (environment) {
            case NORMAL -> Optional.of(clusters.getOverworld(cluster));
            case NETHER -> Optional.of(clusters.getNether(cluster));
            case THE_END -> resolveEnd(cluster);
            default -> Optional.empty();
        };
    }

    public Optional<World> resolveDeathWorld(
            Player player,
            World.Environment respawnEnvironment,
            boolean sameEnvironment
    ) {
        if (sameEnvironment && respawnEnvironment != null) {
            Optional<World> sameWorld = resolve(player, respawnEnvironment);
            if (sameWorld.isPresent()) {
                return sameWorld;
            }
        }
        return resolve(player, World.Environment.NORMAL);
    }

    public double getSearchRadius(World world) {
        Objects.requireNonNull(world, "world");
        double borderRadius = Math.max(
                0.0,
                world.getWorldBorder().getSize() / 2.0 - BORDER_MARGIN
        );

        String worldName = world.getName().toLowerCase(java.util.Locale.ROOT);
        String dimension = world.getEnvironment() == World.Environment.THE_END
                ? "end"
                : world.getEnvironment() == World.Environment.NETHER
                ? "nether"
                : "overworld";

        double configured = plugin.getConfig().getDouble(
                "teleport.rtp-worlds." + dimension + ".search-radius",
                dimension.equals("nether") ? 3_125.0 : 25_000.0
        );
        if (!Double.isFinite(configured) || configured < 0.0) {
            plugin.getLogger().warning(
                    "Invalid RTP radius for " + worldName + "; using world border."
            );
            return borderRadius;
        }
        return configured == 0.0
                ? borderRadius
                : Math.min(configured, borderRadius);
    }

    private Optional<World> resolveEnd(ClusterId cluster) {
        EndWorldFeatureModule endModule = plugin.getFeature(
                EndWorldFeatureModule.class
        );
        if (endModule == null) {
            return Optional.empty();
        }
        World world = endModule.getService().getCurrentWorld(cluster);
        if (world == null) {
            return Optional.empty();
        }
        return Optional.of(world);
    }

    private Optional<ClusterId> currentCluster(Player player) {
        if (player == null || !player.isOnline()) {
            return Optional.empty();
        }
        ClusterFeatureModule module = plugin.getFeature(
                ClusterFeatureModule.class
        );
        return module == null
                ? Optional.empty()
                : module.getCluster(player);
    }

    private void addResolved(List<World> worlds, World world) {
        if (world != null && worlds.stream().noneMatch(
                existing -> existing.getUID().equals(world.getUID())
        )) {
            worlds.add(world);
        }
    }
            }
