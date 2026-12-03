package vn.phuc.pscore.teleport;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record TeleportRequest(
        UUID requesterId,
        String requesterName,
        UUID targetId,
        String targetName,
        Instant createdAt,
        Instant expiresAt
) {
    public TeleportRequest {
        Objects.requireNonNull(requesterId, "requesterId");
        Objects.requireNonNull(requesterName, "requesterName");
        Objects.requireNonNull(targetId, "targetId");
        Objects.requireNonNull(targetName, "targetName");
        Objects.requireNonNull(createdAt, "createdAt");
        Objects.requireNonNull(expiresAt, "expiresAt");

        if (requesterId.equals(targetId)) {
            throw new IllegalArgumentException(
                    "A player cannot request teleport to themselves."
            );
        }

        if (!expiresAt.isAfter(createdAt)) {
            throw new IllegalArgumentException(
                    "Request expiry must be after creation."
            );
        }
    }

    public boolean isExpired(Instant now) {
        return !Objects.requireNonNull(now).isBefore(expiresAt);
    }
}
