
package vn.phuc.pscore.auth;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class AuthFormRateLimiter {

    private final AuthFormRateLimitPolicy policy;

    private final Map<UUID, Deque<Instant>> failures =
            new ConcurrentHashMap<>();

    private final Map<UUID, Instant> lockedUntil =
            new ConcurrentHashMap<>();

    public AuthFormRateLimiter(
            AuthFormRateLimitPolicy policy
    ) {
        this.policy = policy;
    }

    public boolean isAllowed(UUID playerId) {
        Instant now = Instant.now();
        Instant lock = lockedUntil.get(playerId);

        if (lock != null) {
            if (now.isBefore(lock)) {
                return false;
            }

            lockedUntil.remove(playerId, lock);
        }

        Deque<Instant> attempts = failures.get(playerId);

        if (attempts == null) {
            return true;
        }

        synchronized (attempts) {
            removeExpired(attempts, now);

            if (attempts.size() >= policy.maximumAttempts()) {
                lockedUntil.put(
                        playerId,
                        now.plus(policy.lockout())
                );

                return false;
            }
        }

        return true;
    }

    public void recordFailure(UUID playerId) {
        Instant now = Instant.now();

        Deque<Instant> attempts = failures.computeIfAbsent(
                playerId,
                ignored -> new ArrayDeque<>()
        );

        synchronized (attempts) {
            removeExpired(attempts, now);
            attempts.addLast(now);

            if (attempts.size() >= policy.maximumAttempts()) {
                lockedUntil.put(
                        playerId,
                        now.plus(policy.lockout())
                );
            }
        }
    }

    public void recordSuccess(UUID playerId) {
        failures.remove(playerId);
        lockedUntil.remove(playerId);
    }

    public Duration getRemainingLockout(UUID playerId) {
        Instant until = lockedUntil.get(playerId);

        if (until == null) {
            return Duration.ZERO;
        }

        Duration remaining = Duration.between(
                Instant.now(),
                until
        );

        if (remaining.isNegative() || remaining.isZero()) {
            lockedUntil.remove(playerId, until);
            return Duration.ZERO;
        }

        return remaining;
    }

    public void remove(UUID playerId) {
        failures.remove(playerId);
        lockedUntil.remove(playerId);
    }

    public void clear() {
        failures.clear();
        lockedUntil.clear();
    }

    private void removeExpired(
            Deque<Instant> attempts,
            Instant now
    ) {
        Instant cutoff = now.minus(policy.window());

        while (!attempts.isEmpty()
                && attempts.peekFirst().isBefore(cutoff)) {
            attempts.removeFirst();
        }
    }
}
