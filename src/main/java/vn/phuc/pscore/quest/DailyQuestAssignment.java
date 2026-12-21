
package vn.phuc.pscore.quest;

import java.time.LocalDate;
import java.util.Objects;

public record DailyQuestAssignment(
        String playerUuid,
        LocalDate questDate,
        String questKey,
        int progress,
        String progressData,
        Status status,
        long assignedAt,
        Long completedAt,
        Long claimedAt
) {
    public DailyQuestAssignment {
        Objects.requireNonNull(playerUuid, "playerUuid");
        Objects.requireNonNull(questDate, "questDate");
        Objects.requireNonNull(questKey, "questKey");
        Objects.requireNonNull(status, "status");
        progressData = Objects.requireNonNullElse(progressData, "");
    }

    public enum Status {
        ACTIVE,
        COMPLETED,
        CLAIMED
    }
}
