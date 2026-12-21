
package vn.phuc.pscore.stats;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Coordinates active playtime sessions and safely retries unsaved checkpoints. */
public final class PlaytimePersistenceService {

    private final PlaytimeTracker tracker;
    private final StatisticsService statisticsService;
    private final Set<UUID> activePlayers = new HashSet<>();
    private final Map<UUID, Long> pendingSeconds = new HashMap<>();

    public PlaytimePersistenceService(
            PlaytimeTracker tracker,
            StatisticsService statisticsService
    ) {
        this.tracker = Objects.requireNonNull(tracker, "tracker");
        this.statisticsService = Objects.requireNonNull(
                statisticsService,
                "statisticsService"
        );
    }

    public synchronized boolean startSession(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");

        boolean started = tracker.start(playerId);
        if (started) {
            activePlayers.add(playerId);
        }
        return started;
    }

    public synchronized StatisticsSessionResult stopSession(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");

        long seconds = tracker.stop(playerId);
        accumulatePending(playerId, seconds);
        activePlayers.remove(playerId);
        persistPending(playerId);

        return new StatisticsSessionResult(playerId, seconds);
    }

    /**
     * Stores completed seconds and immediately starts a fresh timer before
     * attempting the database write. If SQLite is temporarily unavailable,
     * the unsaved amount remains pending and is retried at the next checkpoint.
     */
    public synchronized StatisticsSessionResult checkpoint(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");

        long seconds = tracker.stop(playerId);
        accumulatePending(playerId, seconds);
        tracker.start(playerId);
        activePlayers.add(playerId);
        persistPending(playerId);

        return new StatisticsSessionResult(playerId, seconds);
    }

    public synchronized void flushAll() {
        Set<UUID> playersToFlush = new HashSet<>(activePlayers);
        playersToFlush.addAll(pendingSeconds.keySet());

        RuntimeException firstFailure = null;
        for (UUID playerId : playersToFlush) {
            try {
                stopSession(playerId);
            } catch (RuntimeException exception) {
                if (firstFailure == null) {
                    firstFailure = new IllegalStateException(
                            "One or more playtime sessions could not be flushed."
                    );
                }
                firstFailure.addSuppressed(exception);
            }
        }

        if (firstFailure != null) {
            throw firstFailure;
        }
    }

    public synchronized boolean isActive(UUID playerId) {
        return tracker.isTracking(playerId);
    }

    public synchronized int getActivePlayerCount() {
        return activePlayers.size();
    }

    public synchronized long getPendingSeconds(UUID playerId) {
        return pendingSeconds.getOrDefault(playerId, 0L);
    }

    private void accumulatePending(UUID playerId, long seconds) {
        if (seconds <= 0L) {
            return;
        }
        pendingSeconds.merge(playerId, seconds, Math::addExact);
    }

    private void persistPending(UUID playerId) {
        long pending = pendingSeconds.getOrDefault(playerId, 0L);
        if (pending <= 0L) {
            return;
        }

        // Remove only after the transaction has completed successfully.
        statisticsService.addPlaytime(playerId, pending);
        pendingSeconds.remove(playerId);
    }
}
