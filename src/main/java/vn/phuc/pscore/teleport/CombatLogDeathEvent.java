package vn.phuc.pscore.teleport;

import org.bukkit.Location;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import java.util.Objects;
import java.util.UUID;

/**
 * Published when a player quits while combat-tagged.
 * HistoryTrackingListener can translate this into a DIE entry for the
 * quitter and a KILL entry for the last attacker.
 */
public final class CombatLogDeathEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID victimId;
    private final String victimName;
    private final UUID killerId;
    private final String killerName;
    private final long occurredAtMillis;
    private final Location deathLocation;

    public CombatLogDeathEvent(
            UUID victimId,
            String victimName,
            UUID killerId,
            String killerName,
            long occurredAtMillis,
            Location deathLocation
    ) {
        this.victimId = Objects.requireNonNull(victimId, "victimId");
        this.victimName = Objects.requireNonNull(victimName, "victimName");
        this.killerId = killerId;
        this.killerName = killerId == null ? null : killerName;

        if (occurredAtMillis < 0L) {
            throw new IllegalArgumentException(
                    "Invalid combat-log timestamp."
            );
        }

        this.occurredAtMillis = occurredAtMillis;
        this.deathLocation = deathLocation == null
                ? null
                : deathLocation.clone();
    }

    public UUID getVictimId() {
        return victimId;
    }

    public String getVictimName() {
        return victimName;
    }

    public UUID getKillerId() {
        return killerId;
    }

    public String getKillerName() {
        return killerName;
    }

    public long getOccurredAtMillis() {
        return occurredAtMillis;
    }

    public Location getDeathLocation() {
        return deathLocation == null ? null : deathLocation.clone();
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
