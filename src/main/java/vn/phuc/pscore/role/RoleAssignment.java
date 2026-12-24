
package vn.phuc.pscore.role;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record RoleAssignment(
        UUID playerId,
        String roleId,
        UUID assignedBy,
        Instant assignedAt,
        Instant expiresAt
) {

    public RoleAssignment {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(roleId, "roleId");
        Objects.requireNonNull(assignedAt, "assignedAt");

        roleId = roleId.trim().toLowerCase(java.util.Locale.ROOT);
        if (roleId.equals("donator")) {
            roleId = "donater";
        }

        if (!roleId.matches("[a-z0-9_-]{1,32}")) {
            throw new IllegalArgumentException(
                    "Invalid role id: " + roleId
            );
        }

        if (expiresAt != null && !expiresAt.isAfter(assignedAt)) {
            throw new IllegalArgumentException(
                    "Role expiry must be later than the assignment time."
            );
        }
    }

    public boolean isExpired(Instant now) {
        Objects.requireNonNull(now, "now");

        return expiresAt != null && !expiresAt.isAfter(now);
    }
}
