package vn.phuc.pscore.history;

import java.util.Objects;
import java.util.UUID;

public record HistoryEntry(
        UUID historyId,
        UUID playerId,
        HistoryCategory category,
        String title,
        String details,
        long amount,
        long occurredAtMillis
) {

    public HistoryEntry {
        Objects.requireNonNull(historyId, "historyId");
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(category, "category");

        title = normalize(title, "title", 120);
        details = normalize(details, "details", 500);

        if (occurredAtMillis < 0L) {
            throw new IllegalArgumentException(
                    "History timestamp cannot be negative."
            );
        }
    }

    public static HistoryEntry create(
            UUID playerId,
            HistoryCategory category,
            String title,
            String details,
            long amount
    ) {
        return new HistoryEntry(
                UUID.randomUUID(),
                playerId,
                category,
                title,
                details,
                amount,
                System.currentTimeMillis()
        );
    }

    private static String normalize(
            String value,
            String field,
            int maxLength
    ) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(
                    field + " cannot be blank."
            );
        }

        String normalized = value.trim();

        if (normalized.length() > maxLength) {
            normalized = normalized.substring(0, maxLength);
        }

        return normalized;
    }
}
