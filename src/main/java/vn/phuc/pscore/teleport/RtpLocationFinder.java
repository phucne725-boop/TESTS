package vn.phuc.pscore.teleport;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;

import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

public final class RtpLocationFinder {

    private static final int MAX_ATTEMPTS = 48;
    private static final int BORDER_MARGIN = 16;
    private static final int NETHER_VERTICAL_MARGIN = 8;

    public Optional<Location> findSafeLocation(World world) {
        Objects.requireNonNull(world);

        double radius = Math.max(
                0.0,
                world.getWorldBorder().getSize() / 2.0
                        - BORDER_MARGIN
        );

        return findSafeLocation(world, radius);
    }

    public Optional<Location> findSafeLocation(
            World world,
            double searchRadius
    ) {
        Objects.requireNonNull(world);

        if (!Double.isFinite(searchRadius)
                || searchRadius <= 0.0) {
            return Optional.empty();
        }

        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            int[] coordinates = randomCoordinates(
                    world,
                    searchRadius
            );

            if (coordinates == null) {
                continue;
            }

            int x = coordinates[0];
            int z = coordinates[1];

            Optional<Integer> safeY = switch (
                    world.getEnvironment()
            ) {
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
        var border = world.getWorldBorder();

        double usableRadius = Math.min(
                searchRadius,
                border.getSize() / 2.0 - BORDER_MARGIN
        );

        if (!Double.isFinite(usableRadius)
                || usableRadius <= 0.0) {
            return null;
        }

        double centerX = border.getCenter().getX();
        double centerZ = border.getCenter().getZ();

        double x = centerX + ThreadLocalRandom.current().nextDouble(
                -usableRadius,
                usableRadius
        );

        double z = centerZ + ThreadLocalRandom.current().nextDouble(
                -usableRadius,
                usableRadius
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

        return new int[]{
                (int) Math.floor(x),
                (int) Math.floor(z)
        };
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

        for (int y = startY;
             y > world.getMinHeight();
             y--) {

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
        int startY = world.getMaxHeight()
                - NETHER_VERTICAL_MARGIN;

        int minimumY = world.getMinHeight()
                + NETHER_VERTICAL_MARGIN;

        for (int y = startY; y > minimumY; y--) {
            if (isSafeStandingPosition(world, x, y, z)) {
                return Optional.of(y);
            }
        }

        return Optional.empty();
    }

    private boolean isSafeLocation(
            World world,
            Location location
    ) {
        if (location.getWorld() != world
                || !world.getWorldBorder().isInside(location)) {
            return false;
        }

        int x = location.getBlockX();
        int y = location.getBlockY();
        int z = location.getBlockZ();

        return isSafeStandingPosition(world, x, y, z);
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
                || isUnsafeMaterial(headType)) {
            return false;
        }

        if (isLeafBlock(groundType)) {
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
