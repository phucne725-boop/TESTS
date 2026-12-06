package vn.phuc.pscore.history;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class SqliteHistoryRepository
        implements HistoryRepository {

    @Override
    public void insert(
            Connection connection,
            HistoryEntry entry
    ) throws SQLException {

        String sql = """
                INSERT INTO player_history (
                    history_id,
                    player_uuid,
                    category,
                    title,
                    details,
                    amount,
                    occurred_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?)
                """;

        try (PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            bindEntry(statement, entry);
            statement.executeUpdate();
        }
    }

    @Override
    public boolean insertIfAbsent(
            Connection connection,
            HistoryEntry entry
    ) throws SQLException {

        String sql = """
                INSERT OR IGNORE INTO player_history (
                    history_id,
                    player_uuid,
                    category,
                    title,
                    details,
                    amount,
                    occurred_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?)
                """;

        try (PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            bindEntry(statement, entry);

            return statement.executeUpdate() == 1;
        }
    }

    private void bindEntry(
            PreparedStatement statement,
            HistoryEntry entry
    ) throws SQLException {

        if (entry == null) {
            throw new IllegalArgumentException(
                    "History entry is required."
            );
        }

        statement.setString(
                1,
                entry.historyId().toString()
        );

        statement.setString(
                2,
                entry.playerId().toString()
        );

        statement.setString(
                3,
                entry.category().name()
        );

        statement.setString(
                4,
                entry.title()
        );

        statement.setString(
                5,
                entry.details()
        );

        statement.setLong(
                6,
                entry.amount()
        );

        statement.setLong(
                7,
                entry.occurredAtMillis()
        );
    }

    @Override
    public List<HistoryEntry> findRecent(
            Connection connection,
            UUID playerId,
            HistoryCategory category,
            int limit,
            int offset
    ) throws SQLException {

        if (playerId == null) {
            throw new IllegalArgumentException(
                    "Player UUID is required."
            );
        }

        if (limit < 1 || limit > 100) {
            throw new IllegalArgumentException(
                    "History page size must be between 1 and 100."
            );
        }

        if (offset < 0) {
            throw new IllegalArgumentException(
                    "History offset cannot be negative."
            );
        }

        boolean filtered = category != null;

        String sql = filtered
                ? """
                    SELECT history_id,
                           player_uuid,
                           category,
                           title,
                           details,
                           amount,
                           occurred_at
                    FROM player_history
                    WHERE player_uuid = ?
                      AND category = ?
                    ORDER BY occurred_at DESC, history_id DESC
                    LIMIT ? OFFSET ?
                    """
                : """
                    SELECT history_id,
                           player_uuid,
                           category,
                           title,
                           details,
                           amount,
                           occurred_at
                    FROM player_history
                    WHERE player_uuid = ?
                    ORDER BY occurred_at DESC, history_id DESC
                    LIMIT ? OFFSET ?
                    """;

        List<HistoryEntry> entries = new ArrayList<>();

        try (PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            int index = 1;

            statement.setString(
                    index++,
                    playerId.toString()
            );

            if (filtered) {
                statement.setString(
                        index++,
                        category.name()
                );
            }

            statement.setInt(
                    index++,
                    limit
            );

            statement.setInt(
                    index,
                    offset
            );

            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    entries.add(map(result));
                }
            }
        }

        return List.copyOf(entries);
    }

    @Override
    public long count(
            Connection connection,
            UUID playerId,
            HistoryCategory category
    ) throws SQLException {

        if (playerId == null) {
            throw new IllegalArgumentException(
                    "Player UUID is required."
            );
        }

        boolean filtered = category != null;

        String sql = filtered
                ? """
                    SELECT COUNT(*)
                    FROM player_history
                    WHERE player_uuid = ?
                      AND category = ?
                    """
                : """
                    SELECT COUNT(*)
                    FROM player_history
                    WHERE player_uuid = ?
                    """;

        try (PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setString(
                    1,
                    playerId.toString()
            );

            if (filtered) {
                statement.setString(
                        2,
                        category.name()
                );
            }

            try (ResultSet result = statement.executeQuery()) {
                return result.next()
                        ? result.getLong(1)
                        : 0L;
            }
        }
    }

    private HistoryEntry map(ResultSet result)
            throws SQLException {

        return new HistoryEntry(
                UUID.fromString(
                        result.getString("history_id")
                ),
                UUID.fromString(
                        result.getString("player_uuid")
                ),
                HistoryCategory.valueOf(
                        result.getString("category")
                ),
                result.getString("title"),
                result.getString("details"),
                result.getLong("amount"),
                result.getLong("occurred_at")
        );
    }
        }
