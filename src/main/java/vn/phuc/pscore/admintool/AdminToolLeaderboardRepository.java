package vn.phuc.pscore.admintool;

import vn.phuc.pscore.database.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Reads the five persisted Top 10 boards from PSCore's existing data sources. */
public final class AdminToolLeaderboardRepository {

    private final DatabaseManager database;

    public AdminToolLeaderboardRepository(DatabaseManager database) {
        this.database = database;
    }

    public List<Entry> top(Board board, int limit) {
        if (limit < 1 || limit > 100) {
            throw new IllegalArgumentException(
                    "Leaderboard limit must be 1..100."
            );
        }

        String sql = """
                SELECT player_uuid, player_name, value
                FROM (%s) leaderboard
                WHERE value > 0
                ORDER BY value DESC,
                         player_name COLLATE NOCASE ASC,
                         player_uuid ASC
                LIMIT ?
                """.formatted(source(board));

        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, limit);
            try (ResultSet result = statement.executeQuery()) {
                List<Entry> entries = new ArrayList<>();
                while (result.next()) {
                    entries.add(new Entry(
                            UUID.fromString(result.getString("player_uuid")),
                            result.getString("player_name"),
                            result.getLong("value")
                    ));
                }
                return List.copyOf(entries);
            }
        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not load " + board.label + " leaderboard.",
                    exception
            );
        }
    }

    public Optional<Rank> rank(Board board, UUID playerId) {
        if (playerId == null) {
            return Optional.empty();
        }

        String sql = """
                SELECT player_uuid, player_name, value
                FROM (%s) leaderboard
                WHERE value > 0
                ORDER BY value DESC,
                         player_name COLLATE NOCASE ASC,
                         player_uuid ASC
                """.formatted(source(board));

        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            int position = 0;
            while (result.next()) {
                position++;
                if (playerId.toString().equals(result.getString("player_uuid"))) {
                    return Optional.of(new Rank(
                            position,
                            result.getLong("value")
                    ));
                }
            }
            return Optional.empty();
        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not load personal leaderboard rank.",
                    exception
            );
        }
    }

    private String source(Board board) {
        return switch (board) {
            case MONEY -> """
                    SELECT uuid AS player_uuid,
                           username AS player_name,
                           balance AS value
                    FROM player_accounts
                    """;
            case PLAYTIME -> """
                    SELECT a.uuid AS player_uuid,
                           a.username AS player_name,
                           s.playtime_seconds AS value
                    FROM player_stats s
                    JOIN player_accounts a ON a.uuid = s.uuid
                    """;
            case KILLS -> """
                    SELECT a.uuid AS player_uuid,
                           a.username AS player_name,
                           s.kills AS value
                    FROM player_stats s
                    JOIN player_accounts a ON a.uuid = s.uuid
                    """;
            case SELL_REVENUE -> """
                    SELECT a.uuid AS player_uuid,
                           a.username AS player_name,
                           SUM(j.amount) AS value
                    FROM player_accounts a
                    JOIN transaction_journal j
                      ON j.target_uuid = a.uuid
                     AND j.transaction_type = 'SERVER_SELL'
                     AND j.status = 'COMPLETED'
                    GROUP BY a.uuid, a.username
                    """;
            case SHOP_SPENDING -> """
                    SELECT a.uuid AS player_uuid,
                           a.username AS player_name,
                           SUM(j.amount) AS value
                    FROM player_accounts a
                    JOIN transaction_journal j
                      ON j.actor_uuid = a.uuid
                     AND j.transaction_type = 'SHOP_PURCHASE'
                     AND j.status = 'COMPLETED'
                    GROUP BY a.uuid, a.username
                    """;
        };
    }

    public enum Board {
        MONEY("money", "Top tiền", "TOP 10 TIỀN"),
        PLAYTIME("playtime", "Top thời gian chơi", "TOP 10 THỜI GIAN CHƠI"),
        KILLS("kills", "Top kills", "TOP 10 KILLS"),
        SELL_REVENUE("sell", "Top tiền bán vật phẩm", "TOP 10 DOANH THU BÁN"),
        SHOP_SPENDING("shop", "Top tiền mua Shop", "TOP 10 CHI TIÊU SHOP");

        private final String key;
        private final String label;
        private final String hologramTitle;

        Board(String key, String label, String hologramTitle) {
            this.key = key;
            this.label = label;
            this.hologramTitle = hologramTitle;
        }

        public String key() {
            return key;
        }

        public String label() {
            return label;
        }

        public String hologramTitle() {
            return hologramTitle;
        }

        public static Optional<Board> fromKey(String key) {
            for (Board board : values()) {
                if (board.key.equalsIgnoreCase(key)) {
                    return Optional.of(board);
                }
            }
            return Optional.empty();
        }
    }

    public record Entry(
            UUID playerId,
            String playerName,
            long value
    ) { }

    public record Rank(
            int position,
            long value
    ) { }
}
