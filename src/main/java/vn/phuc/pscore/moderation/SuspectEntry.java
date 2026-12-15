package vn.phuc.pscore.moderation;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Aggregated, persisted Anti-Cheat evidence for one player. */
public final class SuspectEntry {

    private final UUID playerId;

    private String playerName;
    private String worldName;

    private final long firstDetectedAt;

    private long lastDetectedAt;
    private int score;
    private int evidenceCount;

    private final LinkedHashMap<String, String> reasons =
            new LinkedHashMap<>();

    public SuspectEntry(
            UUID playerId,
            String playerName,
            String worldName,
            long detectedAt
    ) {
        this.playerId = playerId;
        this.playerName = playerName;
        this.worldName = worldName;
        this.firstDetectedAt = detectedAt;
        this.lastDetectedAt = detectedAt;
    }

    public void addEvidence(
            String playerName,
            String worldName,
            String reason,
            String detail,
            int weight,
            long detectedAt
    ) {
        this.playerName = playerName;
        this.worldName = worldName;
        this.lastDetectedAt = detectedAt;

        this.evidenceCount++;

        this.score = Math.min(
                100,
                score + Math.max(1, weight)
        );

        reasons.put(
                reason,
                detail == null ? "" : detail
        );

        while (reasons.size() > 30) {
            reasons.remove(
                    reasons.keySet().iterator().next()
            );
        }
    }

    public UUID playerId() {
        return playerId;
    }

    public String playerName() {
        return playerName;
    }

    public String worldName() {
        return worldName;
    }

    public long firstDetectedAt() {
        return firstDetectedAt;
    }

    public long lastDetectedAt() {
        return lastDetectedAt;
    }

    public int score() {
        return score;
    }

    public int evidenceCount() {
        return evidenceCount;
    }

    public int distinctChecks() {
        return reasons.size();
    }

    public Map<String, String> reasons() {
        return Map.copyOf(reasons);
    }

    public String reasonSummary() {
        return String.join(", ", reasons.keySet());
    }
}
