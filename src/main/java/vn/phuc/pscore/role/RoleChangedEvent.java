package vn.phuc.pscore.role;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Fired after a persisted Minecraft role is assigned or revoked. */
public final class RoleChangedEvent extends Event {

    public enum ChangeType {
        ASSIGNED,
        UPDATED,
        REVOKED
    }

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID playerId;
    private final String roleId;
    private final ChangeType changeType;
    private final Instant expiresAt;

    public RoleChangedEvent(
            UUID playerId,
            String roleId,
            ChangeType changeType,
            Instant expiresAt
    ) {
        this.playerId = Objects.requireNonNull(playerId, "playerId");
        this.roleId = Objects.requireNonNull(roleId, "roleId");
        this.changeType = Objects.requireNonNull(changeType, "changeType");
        this.expiresAt = expiresAt;
    }

    public UUID getPlayerId() {
        return playerId;
    }

    public String getRoleId() {
        return roleId;
    }

    public ChangeType getChangeType() {
        return changeType;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
