
package vn.phuc.pscore.admintool;

import vn.phuc.pscore.database.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Reads the ten AdminTool leaderboards from PSCore's persisted data sources. */
public final class AdminToolLeaderboardRepository {

    private final DatabaseManager database;

    public AdminToolLeaderboardRepository(DatabaseManager database) {
        this.database = Objects.requireNonNull(database, "database");
    }

    public List<Entry> top(Board board, int limit) {
        Objects.requireNonNull(board, "board");
        if (limit < 1 || limit > 100) {
            throw new IllegalArgumentException(
                    "Leaderboard limit must be between 1 and 100."
            );
        }

        String sql = orderedSource(board) + " LIMIT ?";
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, limit);
            try (ResultSet result = statement.executeQuery()) {
                List<Entry> entries = new ArrayList<>();
                while (result.next()) {
                    entries.add(new Entry(
                            result.getString("entry_id"),
                            result.getString("entry_name"),
                            result.getLong("value")
                    ));
                }
                return List.copyOf(entries);
            }
        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not load " + board.label() + " leaderboard.",
                    exception
            );
        }
    }

    /**
     * Returns the private rank line for a player. For team boards, the rank is
     * the best-ranked team that the viewer currently belongs to in either
     * cluster. This information is only returned to the caller's AdminTool GUI.
     */
    public Optional<Rank> rank(Board board, UUID playerId) {
        Objects.requireNonNull(board, "board");
        if (playerId == null) {
            return Optional.empty();
        }

        try (Connection connection = database.getConnection()) {
            Set<String> viewerEntries = board.isTeamBoard()
                    ? loadTeamMembershipKeys(connection, playerId)
                    : Set.of(playerId.toString());
            if (viewerEntries.isEmpty()) {
                return Optional.empty();
            }

            try (PreparedStatement statement = connection.prepareStatement(
                    orderedSource(board)
            ); ResultSet result = statement.executeQuery()) {
                int position = 0;
                while (result.next()) {
                    String entryId = result.getString("entry_id");
                    long value = result.getLong("value");
                    if (value <= 0L) {
                        continue;
                    }
                    position++;
                    if (viewerEntries.contains(entryId)) {
                        return Optional.of(new Rank(
                                position,
                                result.getString("entry_name"),
                                value
                        ));
                    }
                }
            }
            return Optional.empty();
        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not load personal " + board.label() + " rank.",
                    exception
            );
        }
    }

    private Set<String> loadTeamMembershipKeys(
            Connection connection,
            UUID playerId
    ) throws SQLException {
        Set<String> keys = new HashSet<>();
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT cluster_id, team_id
                FROM cluster_team_members
                WHERE player_uuid = ?
                """)) {
            statement.setString(1, playerId.toString());
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    keys.add(
                            result.getString("cluster_id")
                                    + ":"
                                    + result.getString("team_id")
                    );
                }
            }
        }
        return keys;
    }

    private String orderedSource(Board board) {
        return """
                SELECT entry_id, entry_name, value
                FROM (%s) leaderboard
                WHERE value > 0
                ORDER BY value DESC,
                         entry_name COLLATE NOCASE ASC,
                         entry_id ASC
                """.formatted(source(board));
    }

    private String source(Board board) {
        return switch (board) {
            case ECO_MONEY -> """
                    SELECT a.uuid AS entry_id,
                           a.username AS entry_name,
                           a.balance AS value
                    FROM player_accounts a
                    JOIN cluster_player_stats s
                      ON s.player_uuid = a.uuid
                     AND s.cluster_id = 'eco'
                    """;
            case ECO_PLAYTIME -> playerClusterSource("eco", "playtime_seconds");
            case ECO_KILLS -> playerClusterSource("eco", "kills");
            case SURVIVAL_PLAYTIME -> playerClusterSource("survival", "playtime_seconds");
            case SURVIVAL_KILLS -> playerClusterSource("survival", "kills");
            case SELL_REVENUE -> """
                    SELECT a.uuid AS entry_id,
                           a.username AS entry_name,
                           SUM(j.amount) AS value
                    FROM player_accounts a
                    JOIN transaction_journal j
                      ON j.actor_uuid = a.uuid
                     AND j.transaction_type = 'SERVER_SELL'
                     AND j.status = 'COMPLETED'
                    JOIN cluster_player_stats s
                      ON s.player_uuid = a.uuid
                     AND s.cluster_id = 'eco'
                    GROUP BY a.uuid, a.username
                    """;
            case SHOP_SPENDING -> """
                    SELECT a.uuid AS entry_id,
                           a.username AS entry_name,
                           SUM(h.total_price) AS value
                    FROM player_accounts a
                    JOIN shop_purchase_history h
                      ON h.player_uuid = a.uuid
                    JOIN cluster_player_stats s
                      ON s.player_uuid = a.uuid
                     AND s.cluster_id = 'eco'
                    GROUP BY a.uuid, a.username
                    """;
            case TEAM_KILLS -> """
                    SELECT ts.cluster_id || ':' || ts.team_id AS entry_id,
                           t.team_name || ' (' || UPPER(ts.cluster_id) || ')' AS entry_name,
                           ts.kills AS value
                    FROM cluster_team_stats ts
                    JOIN cluster_teams t
                      ON t.cluster_id = ts.cluster_id
                     AND t.team_id = ts.team_id
                    """;
            case TEAM_ACTIVITY -> """
                    SELECT t.cluster_id || ':' || t.team_id AS entry_id,
                           t.team_name || ' (' || UPPER(t.cluster_id) || ')' AS entry_name,
                           COALESCE(SUM(s.playtime_seconds), 0) AS value
                    FROM cluster_teams t
                    LEFT JOIN cluster_team_members m
                      ON m.cluster_id = t.cluster_id
                     AND m.team_id = t.team_id
                    LEFT JOIN cluster_player_stats s
                      ON s.cluster_id = m.cluster_id
                     AND s.player_uuid = m.player_uuid
                    GROUP BY t.cluster_id, t.team_id, t.team_name
                    """;
            case TEAM_SIZE -> """
                    SELECT t.cluster_id || ':' || t.team_id AS entry_id,
                           t.team_name || ' (' || UPPER(t.cluster_id) || ')' AS entry_name,
                           COUNT(m.player_uuid) AS value
                    FROM cluster_teams t
                    LEFT JOIN cluster_team_members m
                      ON m.cluster_id = t.cluster_id
                     AND m.team_id = t.team_id
                    GROUP BY t.cluster_id, t.team_id, t.team_name
                    """;
        };
    }

    private String playerClusterSource(String clusterId, String column) {
        if (!clusterId.equals("eco") && !clusterId.equals("survival")) {
            throw new IllegalArgumentException("Unsupported cluster leaderboard.");
        }
        if (!column.equals("playtime_seconds") && !column.equals("kills")) {
            throw new IllegalArgumentException("Unsupported cluster statistic.");
        }
        return """
                SELECT a.uuid AS entry_id,
                       a.username AS entry_name,
                       s.%s AS value
                FROM cluster_player_stats s
                JOIN player_accounts a ON a.uuid = s.player_uuid
                WHERE s.cluster_id = '%s'
                """.formatted(column, clusterId);
    }

    public enum Board {
        ECO_MONEY(
                "eco-money", "Eco - Tài sản", "TOP 10 TÀI SẢN ECO", ValueKind.MONEY, true
        ),
        ECO_PLAYTIME(
                "eco-playtime", "Eco - Thời gian chơi", "TOP 10 PLAYTIME ECO", ValueKind.TIME, true
        ),
        ECO_KILLS(
                "eco-kills", "Eco - Kills", "TOP 10 KILLS ECO", ValueKind.NUMBER, true
        ),
        SELL_REVENUE(
                "eco-sell", "Eco - Tiền bán vật phẩm", "TOP 10 BÁN VẬT PHẨM ECO", ValueKind.MONEY, true
        ),
        SHOP_SPENDING(
                "eco-shop", "Eco - Chi tiêu Shop", "TOP 10 CHI TIÊU SHOP ECO", ValueKind.MONEY, true
        ),
        SURVIVAL_PLAYTIME(
                "survival-playtime", "Survival - Thời gian chơi", "TOP 10 PLAYTIME SURVIVAL", ValueKind.TIME, true
        ),
        SURVIVAL_KILLS(
                "survival-kills", "Survival - Kills", "TOP 10 KILLS SURVIVAL", ValueKind.NUMBER, true
        ),
        TEAM_KILLS(
                "team-kills", "Team - Tổng kills", "TOP 10 TEAM KILLS", ValueKind.NUMBER, false
        ),
        TEAM_ACTIVITY(
                "team-activity", "Team - Hoạt động", "TOP 10 TEAM HOẠT ĐỘNG", ValueKind.TIME, false
        ),
        TEAM_SIZE(
                "team-size", "Team - Thành viên", "TOP 10 TEAM THÀNH VIÊN", ValueKind.NUMBER, false
        );

        private final String key;
        private final String label;
        private final String hologramTitle;
        private final ValueKind valueKind;
        private final boolean playerBoard;

        Board(
                String key,
                String label,
                String hologramTitle,
                ValueKind valueKind,
                boolean playerBoard
        ) {
            this.key = key;
            this.label = label;
            this.hologramTitle = hologramTitle;
            this.valueKind = valueKind;
            this.playerBoard = playerBoard;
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

        public ValueKind valueKind() {
            return valueKind;
        }

        public boolean isPlayerBoard() {
            return playerBoard;
        }

        public boolean isTeamBoard() {
            return !playerBoard;
        }
    }

    public enum ValueKind {
        MONEY,
        TIME,
        NUMBER
    }

    public record Entry(
            String entryId,
            String entryName,
            long value
    ) { }

    public record Rank(
            int position,
            String entryName,
            long value
    ) { }
}
