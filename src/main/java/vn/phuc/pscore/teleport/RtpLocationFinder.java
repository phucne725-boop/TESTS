package vn.phuc.pscore.teleport;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.block.Block;

import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Finds safe RTP locations without descending into caves in surface worlds.
 */
public final class RtpLocationFinder {

    private static final int OVERWORLD_ATTEMPTS = 160;
    private static final int NETHER_ATTEMPTS = 220;
    private static final int END_ATTEMPTS = 220;

    private static final double BORDER_MARGIN = 16.0;
    private static final double WORLD_SPAWN_EXCLUSION_RADIUS = 128.0;
    private static final int NETHER_VERTICAL_MARGIN = 8;
    private static final double DEATH_LOCATION_EXCLUSION_RADIUS = 512.0;

    public Optional<Location> findSafeLocation(World world) {
        Objects.requireNonNull(world, "world");

        return findSafeLocation(
                world,
                Math.max(
                        0.0,
                        world.getWorldBorder().getSize() / 2.0
                                - BORDER_MARGIN
                )
        );
    }

    public Optional<Location> findSafeLocation(
            World world,
            double searchRadius
    ) {
        return findSafeLocation(
                world,
                searchRadius,
                null
        );
    }

    public Optional<Location> findSafeLocation(
            World world,
            double searchRadius,
            Location avoidLocation
    ) {
        Objects.requireNonNull(world, "world");

        WorldBorder border = world.getWorldBorder();

        double usableRadius = Math.min(
                searchRadius,
                border.getSize() / 2.0 - BORDER_MARGIN
        );

        if (!Double.isFinite(usableRadius)
                || usableRadius <= 0.0) {
            return Optional.empty();
        }

        int attempts = switch (world.getEnvironment()) {
            case NORMAL -> OVERWORLD_ATTEMPTS;
            case NETHER -> NETHER_ATTEMPTS;
            case THE_END -> END_ATTEMPTS;
            default -> OVERWORLD_ATTEMPTS;
        };

        for (int attempt = 0; attempt < attempts; attempt++) {
            int[] coordinates = randomCoordinates(
                    world,
                    usableRadius
            );

            if (coordinates == null) {
                continue;
            }

            int x = coordinates[0];
            int z = coordinates[1];

            if (isInsideWorldSpawnExclusion(world, x, z)
                    || isInsideDeathLocationExclusion(
                            world,
                            x,
                            z,
                            avoidLocation
                    )) {
                continue;
            }

            Optional<Integer> safeY = switch (world.getEnvironment()) {
                /*
                 * Do not scan downward in the Overworld or End.
                 * This avoids selecting an underground cave.
                 */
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

    private int[] randomCoordinates(
            World world,
            double searchRadius
    ) {
        WorldBorder border = world.getWorldBorder();

        double radius = Math.min(
                searchRadius,
                border.getSize() / 2.0 - BORDER_MARGIN
        );

        if (!Double.isFinite(radius) || radius <= 0.0) {
            return null;
        }

        double centerX = border.getCenter().getX();
        double centerZ = border.getCenter().getZ();

        int x = (int) Math.floor(
                centerX
                        + ThreadLocalRandom.current().nextDouble(
                                -radius,
                                radius
                        )
        );

        int z = (int) Math.floor(
                centerZ
                        + ThreadLocalRandom.current().nextDouble(
                                -radius,
                                radius
                        )
        );

        Location probe = new Location(
                world,
                x + 0.5,
                world.getMinHeight() + 1,
                z + 0.5
        );

        return border.isInside(probe)
                ? new int[]{x, z}
                : null;
    }

    private boolean isInsideWorldSpawnExclusion(
            World world,
            int x,
            int z
    ) {
        Location spawn = world.getSpawnLocation();

        double dx = (x + 0.5) - spawn.getX();
        double dz = (z + 0.5) - spawn.getZ();

        return dx * dx + dz * dz
                < WORLD_SPAWN_EXCLUSION_RADIUS
                * WORLD_SPAWN_EXCLUSION_RADIUS;
    }

    private boolean isInsideDeathLocationExclusion(
            World world,
            int x,
            int z,
            Location avoidLocation
    ) {
        if (avoidLocation == null
                || avoidLocation.getWorld() == null
                || !avoidLocation.getWorld().getUID().equals(world.getUID())) {
            return false;
        }

        double dx = (x + 0.5) - avoidLocation.getX();
        double dz = (z + 0.5) - avoidLocation.getZ();

        return dx * dx + dz * dz
                < DEATH_LOCATION_EXCLUSION_RADIUS
                * DEATH_LOCATION_EXCLUSION_RADIUS;
    }

    private Optional<Integer> findSurfaceY(
            World world,
            int x,
            int z
    ) {
        int groundY = world.getHighestBlockYAt(x, z);
        int feetY = groundY + 1;

        if (feetY <= world.getMinHeight()
                || feetY + 1 >= world.getMaxHeight()) {
            return Optional.empty();
        }

        Block ground = world.getBlockAt(x, groundY, z);

        if (!ground.getType().isSolid()
                || ground.isLiquid()
                || ground.getType().name().endsWith("_LEAVES")) {
            return Optional.empty();
        }

        /*
         * Require three clear blocks above the ground.
         * This rejects covered columns and many holes/overhangs.
         */
        for (int y = feetY; y <= feetY + 2; y++) {
            Block block = world.getBlockAt(x, y, z);

            if (!block.isPassable()
                    || block.isLiquid()
                    || isUnsafeMaterial(block.getType())) {
                return Optional.empty();
            }
        }

        return Optional.of(feetY);
    }

    private Optional<Integer> findNetherY(
            World world,
            int x,
            int z
    ) {
        int startY = world.getMaxHeight() - NETHER_VERTICAL_MARGIN;
        int minimumY = world.getMinHeight() + NETHER_VERTICAL_MARGIN;

        for (int y = startY; y > minimumY; y--) {
            if (!isSafeStandingPosition(world, x, y, z)) {
                continue;
            }

            /*
             * Avoid narrow enclosed pockets.
             * Require several clear blocks above the candidate.
             */
            boolean clearAbove = true;

            for (int checkY = y + 2;
                 checkY <= Math.min(world.getMaxHeight() - 2, y + 8);
                 checkY++) {

                if (!world.getBlockAt(x, checkY, z).isPassable()) {
                    clearAbove = false;
                    break;
                }
            }

            if (clearAbove) {
                return Optional.of(y);
            }
        }

        return Optional.empty();
    }

    public boolean isSafeLocation(Location location) {
        if (location == null || location.getWorld() == null) {
            return false;
        }

        return isSafeLocation(
                location.getWorld(),
                location
        );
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
                || groundType.name().endsWith("_LEAVES")) {
            return false;
        }

        return feet.isPassable() && head.isPassable();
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
