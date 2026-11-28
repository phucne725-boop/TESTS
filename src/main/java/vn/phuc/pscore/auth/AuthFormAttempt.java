
package vn.phuc.pscore.auth;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record AuthFormAttempt(
        UUID playerId,
        Instant attemptedAt,
        boolean successful
) {
    public AuthFormAttempt {
        Objects.requireNonNull(playerId);
        Objects.requireNonNull(attemptedAt);
    }
}
