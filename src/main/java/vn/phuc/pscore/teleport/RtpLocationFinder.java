package vn.phuc.pscore.teleport;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.util.Vector;

import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

public final class RtpLocationFinder {

    private static final int MAX_ATTEMPTS_PER_WORLD = 40;
    private static final int BORDER_MARGIN = 16;

    public Optional<Location> findSafeLocation(World world) {
        Objects.requireNonNull(world);

        double defaultRadius = Math.max(
                1.0,
                world.getWorldBorder().getSize() / 2.0
                        - BORDER_MARGIN
        );

        return findSafeLocation(world, defaultRadius);
    }

    public Optional<Location> findSafeLocation(
            World world,
            double searchRadius
    ) {
        Objects.requireNonNull(world);

        if (!Double.isFinite(searchRadius) || searchRadius <= 0.0) {
            return Optional.empty();
        }

        for (int attempt = 0;
             attempt < MAX_ATTEMPTS_PER_WORLD;
             attempt++) {

            Vector coordinates = randomCoordinates(
                    world,
                    searchRadius
            );

            if (coordinates == null) {
                continue;
            }

            int x = coordinates.getBlockX();
            int z = coordinates.getBlockZ();

            Optional<Integer> safeY =
                    world.getEnvironment() == World.Environment.NETHER
                            ? findNetherY(world, x, z)
                            : findSurfaceY(world, x, z);

            if (safeY.isEmpty()) {
                continue;
            }

            Location location = new Location(
                    world,
                    x + 0.5,
                    safeY.get(),
                    z + 0.5
            );

            if (world.getWorldBorder().isInside(location)) {
                return Optional.of(location);
            }
        }

        return Optional.empty();
    }

    private Vector randomCoordinates(
            World world,
            double searchRadius
    ) {
        var border = world.getWorldBorder();

        double borderRadius =
                border.getSize() / 2.0 - BORDER_MARGIN;

        if (borderRadius <= 0.0) {
            return null;
        }

        double radius = Math.min(
                searchRadius,
                borderRadius
        );

        if (radius <= 0.0) {
            return null;
        }

        double offsetX = ThreadLocalRandom.current().nextDouble(
                -radius,
                radius
        );

        double offsetZ = ThreadLocalRandom.current().nextDouble(
                -radius,
                radius
        );

        double x = border.getCenter().getX() + offsetX;
        double z = border.getCenter().getZ() + offsetZ;

        Location probe = new Location(
                world,
                x,
                world.getMinHeight(),
                z
        );

        if (!border.isInside(probe)) {
            return null;
        }

        return new Vector(
                Math.floor(x),
                0,
                Math.floor(z)
        );
    }

    private Optional<Integer> findSurfaceY(
            World world,
            int x,
            int z
    ) {
        int highest = world.getHighestBlockYAt(x, z);

        int startY = Math.min(
                highest + 1,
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
        int startY = world.getMaxHeight() - 2;

        for (int y = startY; y > world.getMinHeight(); y--) {
            if (isSafeStandingPosition(world, x, y, z)) {
                return Optional.of(y);
            }
        }

        return Optional.empty();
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

        if (!ground.getType().isSolid()
                || isUnsafeMaterial(ground.getType())
                || isUnsafeMaterial(feet.getType())
                || isUnsafeMaterial(head.getType())) {
            return false;
        }

        if (ground.isLiquid()
                || feet.isLiquid()
                || head.isLiquid()) {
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
                 CAMPFIRE,
                 SOUL_CAMPFIRE,
                 POWDER_SNOW,
                 SWEET_BERRY_BUSH,
                 WITHER_ROSE,
                 POINTED_DRIPSTONE,
                 COBWEB -> true;

            default -> false;
        };
    }
                    }
