package vn.phuc.pscore.home;

import org.bukkit.Location;
import org.bukkit.World;

import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

public record HomeLocation(
        UUID playerId,
        String homeKey,
        UUID worldId,
        String worldName,
        double x,
        double y,
        double z,
        float yaw,
        float pitch,
        Instant createdAt
) {
    public HomeLocation {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(homeKey, "homeKey");
        Objects.requireNonNull(worldId, "worldId");
        Objects.requireNonNull(worldName, "worldName");
        Objects.requireNonNull(createdAt, "createdAt");

        homeKey = homeKey.trim().toLowerCase(Locale.ROOT);
        worldName = worldName.trim();

        if (!homeKey.matches("[a-z0-9_-]{1,32}")) {
            throw new IllegalArgumentException("Invalid home key.");
        }

        if (worldName.isBlank()) {
            throw new IllegalArgumentException("World name cannot be blank.");
        }

        if (!Double.isFinite(x)
                || !Double.isFinite(y)
                || !Double.isFinite(z)
                || !Float.isFinite(yaw)
                || !Float.isFinite(pitch)) {
            throw new IllegalArgumentException(
                    "Home coordinates must be finite."
            );
        }
    }

    public static HomeLocation from(
            UUID playerId,
            String homeKey,
            Location location
    ) {
        Objects.requireNonNull(location, "location");

        World world = Objects.requireNonNull(
                location.getWorld(),
                "Location world"
        );

        return new HomeLocation(
                playerId,
                homeKey,
                world.getUID(),
                world.getName(),
                location.getX(),
                location.getY(),
                location.getZ(),
                location.getYaw(),
                location.getPitch(),
                Instant.now()
        );
    }

    public Location toLocation(World world) {
        Objects.requireNonNull(world, "world");

        return new Location(
                world,
                x,
                y,
                z,
                yaw,
                pitch
        );
    }
}
