
package vn.phuc.pscore.tool;

import vn.phuc.pscore.database.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

/** Atomically limits each Survival player to one NPC-crafted item per Vietnam day. */
public final class SurvivalToolCraftLimitService {

    private static final ZoneId SERVER_ZONE =
            ZoneId.of("Asia/Ho_Chi_Minh");

    private final DatabaseManager database;

    public SurvivalToolCraftLimitService(DatabaseManager database) {
        this.database = database;
    }

    /**
     * Attempts to reserve today's single craft slot.
     * The database primary key guarantees that all four recipes share one limit.
     */
    public boolean tryClaim(UUID playerId, String toolKey) {
        String sql = """
                INSERT OR IGNORE INTO survival_daily_tool_crafts
                    (player_uuid, craft_date, tool_key, crafted_at)
                VALUES (?, ?, ?, ?)
                """;

        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setString(1, playerId.toString());
            statement.setString(
                    2,
                    LocalDate.now(SERVER_ZONE).toString()
            );
            statement.setString(3, toolKey);
            statement.setLong(4, System.currentTimeMillis());

            return statement.executeUpdate() == 1;
        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not reserve today's Survival tool craft: "
                            + exception.getMessage(),
                    exception
            );
        }
    }

    public String getTodaysCraft(UUID playerId) {
        String sql = """
                SELECT tool_key
                FROM survival_daily_tool_crafts
                WHERE player_uuid = ? AND craft_date = ?
                """;

        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setString(1, playerId.toString());
            statement.setString(
                    2,
                    LocalDate.now(SERVER_ZONE).toString()
            );

            try (ResultSet result = statement.executeQuery()) {
                return result.next()
                        ? result.getString("tool_key")
                        : null;
            }
        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not read today's Survival tool craft: "
                            + exception.getMessage(),
                    exception
            );
        }
    }
}
