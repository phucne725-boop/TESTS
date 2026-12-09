package vn.phuc.pscore.moderation;

import java.util.UUID;

/** Immutable persisted ban record. A null expiry represents a permanent ban. */
public record PlayerBan(
        UUID playerId,
        String playerName,
        UUID bannedById,
        String bannedByName,
        String reason,
        long createdAtMillis,
        Long expiresAtMillis
) {

    public boolean isActive(long nowMillis) {
        return expiresAtMillis == null
                || expiresAtMillis > nowMillis;
    }
}
