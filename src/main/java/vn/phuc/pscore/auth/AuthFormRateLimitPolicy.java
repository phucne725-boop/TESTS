
package vn.phuc.pscore.auth;

import java.time.Duration;
import java.util.Objects;

public record AuthFormRateLimitPolicy(
        int maximumAttempts,
        Duration window,
        Duration lockout
) {
    public AuthFormRateLimitPolicy {
        Objects.requireNonNull(window);
        Objects.requireNonNull(lockout);

        if (maximumAttempts < 1) {
            throw new IllegalArgumentException(
                    "Maximum attempts must be positive."
            );
        }

        if (window.isZero() || window.isNegative()
                || lockout.isNegative()) {
            throw new IllegalArgumentException(
                    "Invalid rate limit duration."
            );
        }
    }

    public static AuthFormRateLimitPolicy defaults() {
        return new AuthFormRateLimitPolicy(
                5,
                Duration.ofMinutes(1),
                Duration.ofMinutes(2)
        );
    }
}
