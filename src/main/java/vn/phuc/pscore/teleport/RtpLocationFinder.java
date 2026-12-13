package vn.phuc.pscore.teleport;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.block.Block;

import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

/** Finds safe random locations inside each dimension's WorldBorder. */
public final class RtpLocationFinder {

    private static final int OVERWORLD_ATTEMPTS = 128;
    private static final int NETHER_ATTEMPTS = 160;
    private static final int END_ATTEMPTS = 256;

    private static final double BORDER_MARGIN = 16.0;

    // Không RTP vào khu vực bán kính 128 block quanh World Spawn cũ.
    private static final double WORLD_SPAWN_EXCLUSION_RADIUS = 128.0;

    private static final int NETHER_VERTICAL_MARGIN = 8;

    public Optional<Location> findSafeLocation(World world) {
        Objects.requireNonNull(world, "world");

        double radius = Math.max(
                0.0,
                world.getWorldBorder().getSize() / 2.0 - BORDER_MARGIN
        );

        return findSafeLocation(world, radius);
    }

    /**
     * Search radius is measured from the WorldBorder center.
     * Locations near the old world spawn are excluded.
     */
    public Optional<Location> findSafeLocation(
            World world,
            double searchRadius
    ) {
        Objects.requireNonNull(world, "world");

        WorldBorder border = world.getWorldBorder();

        double usableRadius = Math.min(
                searchRadius,
                border.getSize() / 2.0 - BORDER_MARGIN
        );

        if (!Double.isFinite(usableRadius) || usableRadius <= 0.0) {
            return Optional.empty();
        }

        int attempts = getAttempts(world);

        for (int attempt = 0; attempt < attempts; attempt++) {
            int[] coordinates = randomCoordinates(world, usableRadius);

            if (coordinates == null) {
                continue;
            }

            int x = coordinates[0];
            int z = coordinates[1];

            if (isInsideWorldSpawnExclusion(world, x, z)) {
                continue;
            }

            Optional<Integer> safeY = switch (world.getEnvironment()) {
                case NORMAL, THE_END -> findSurfaceY(world, x, z);
                case NETHER -> findNetherY(world, x, z);
                default -> Optional.empty();
            };

            if (safeY.isEmpty()) {
                continue;
            }

            Location candidate = new Location(
                    world,
                    x + 0.5,
                    safeY.get(),
                    z + 0.5
            );

            if (isSafeLocation(world, candidate)) {
                return Optional.of(candidate);
            }
        }

        return Optional.empty();
    }

    private int getAttempts(World world) {
        return switch (world.getEnvironment()) {
            case NORMAL -> OVERWORLD_ATTEMPTS;
            case NETHER -> NETHER_ATTEMPTS;
            case THE_END -> END_ATTEMPTS;
            default -> OVERWORLD_ATTEMPTS;
        };
    }

    private int[] randomCoordinates(World world, double searchRadius) {
        WorldBorder border = world.getWorldBorder();

        double usableRadius = Math.min(
                searchRadius,
                border.getSize() / 2.0 - BORDER_MARGIN
        );

        if (!Double.isFinite(usableRadius) || usableRadius <= 0.0) {
            return null;
        }

        double centerX = border.getCenter().getX();
        double centerZ = border.getCenter().getZ();

        int x = (int) Math.floor(
                centerX + ThreadLocalRandom.current().nextDouble(
                        -usableRadius,
                        usableRadius
                )
        );

        int z = (int) Math.floor(
                centerZ + ThreadLocalRandom.current().nextDouble(
                        -usableRadius,
                        usableRadius
                )
        );

        Location probe = new Location(
                world,
                x + 0.5,
                world.getMinHeight() + 1,
                z + 0.5
        );

        if (!border.isInside(probe)) {
            return null;
        }

        return new int[]{x, z};
    }

    private boolean isInsideWorldSpawnExclusion(
            World world,
            int x,
            int z
    ) {
        Location spawn = world.getSpawnLocation();

        double dx = (x + 0.5) - spawn.getX();
        double dz = (z + 0.5) - spawn.getZ();

        double radiusSquared =
                WORLD_SPAWN_EXCLUSION_RADIUS
                        * WORLD_SPAWN_EXCLUSION_RADIUS;

        return dx * dx + dz * dz < radiusSquared;
    }

    private Optional<Integer> findSurfaceY(
            World world,
            int x,
            int z
    ) {
        int startY = Math.min(
                world.getHighestBlockYAt(x, z) + 1,
                world.getMaxHeight() - 2
        );

        for (int y = startY; y > world.getMinHeight(); y--) {
            if (isSafeStandingPosition(world, x, y, z)) {
                return Optional.of(y);
            }
        }

        return Optional.empty();
    }

    private Optional<Integer> findNetherY(
            World world,
            int x,
            int z
    ) {
        int startY = world.getMaxHeight() - NETHER_VERTICAL_MARGIN;
        int minimumY = world.getMinHeight() + NETHER_VERTICAL_MARGIN;

        for (int y = startY; y > minimumY; y--) {
            if (isSafeStandingPosition(world, x, y, z)) {
                return Optional.of(y);
            }
        }

        return Optional.empty();
    }

    /** Returns whether a saved location is safe for a player to stand at. */
    public boolean isSafeLocation(Location location) {
        if (location == null || location.getWorld() == null) {
            return false;
        }

        return isSafeLocation(location.getWorld(), location);
    }

    private boolean isSafeLocation(
            World world,
            Location location
    ) {
        if (location.getWorld() != world
                || !world.getWorldBorder().isInside(location)
                || isInsideWorldSpawnExclusion(
                        world,
                        location.getBlockX(),
                        location.getBlockZ()
                )) {
            return false;
        }

        return isSafeStandingPosition(
                world,
                location.getBlockX(),
                location.getBlockY(),
                location.getBlockZ()
        );
    }

    private boolean isSafeStandingPosition(
            World world,
            int x,
            int y,
            int z
    ) {
        if (y <= world.getMinHeight()
                || y + 1 >= world.getMaxHeight()) {
            return false;
        }

        Block ground = world.getBlockAt(x, y - 1, z);
        Block feet = world.getBlockAt(x, y, z);
        Block head = world.getBlockAt(x, y + 1, z);

        Material groundType = ground.getType();
        Material feetType = feet.getType();
        Material headType = head.getType();

        if (!groundType.isSolid()
                || ground.isLiquid()
                || feet.isLiquid()
                || head.isLiquid()) {
            return false;
        }

        if (isUnsafeMaterial(groundType)
                || isUnsafeMaterial(feetType)
                || isUnsafeMaterial(headType)
                || isLeafBlock(groundType)) {
            return false;
        }

        return feet.isPassable() && head.isPassable();
    }

    private boolean isLeafBlock(Material material) {
        return material.name().endsWith("_LEAVES");
    }

    private boolean isUnsafeMaterial(Material material) {
        return switch (material) {
            case BEDROCK,
                 MAGMA_BLOCK,
                 CACTUS,
                 FIRE,
                 SOUL_FIRE,
                 LAVA,
                 WATER,
                 BUBBLE_COLUMN,
                 CAMPFIRE,
                 SOUL_CAMPFIRE,
                 POWDER_SNOW,
                 SWEET_BERRY_BUSH,
                 WITHER_ROSE,
                 POINTED_DRIPSTONE,
                 COBWEB,
                 SOUL_SAND,
                 SOUL_SOIL -> true;
            default -> false;
        };
    }
        }
