package vn.phuc.pscore.teleport;

import org.bukkit.Location;

import java.util.Objects;
import java.util.UUID;

public final class PendingTeleport {

    private final UUID playerId;
    private final Location destination;
    private final String destinationName;

    private int remainingSeconds;

    public PendingTeleport(
            UUID playerId,
            Location destination,
            String destinationName,
            int remainingSeconds
    ) {
        this.playerId = Objects.requireNonNull(playerId);
        this.destination = Objects.requireNonNull(destination).clone();
        this.destinationName = Objects.requireNonNull(destinationName);

        if (remainingSeconds < 1) {
            throw new IllegalArgumentException(
                    "Remaining seconds must be positive."
            );
        }

        this.remainingSeconds = remainingSeconds;
    }

    public UUID playerId() {
        return playerId;
    }

    public Location destination() {
        return destination.clone();
    }

    public String destinationName() {
        return destinationName;
    }

    public int remainingSeconds() {
        return remainingSeconds;
    }

    public int tick() {
        if (remainingSeconds > 0) {
            remainingSeconds--;
        }

        return remainingSeconds;
    }
}
