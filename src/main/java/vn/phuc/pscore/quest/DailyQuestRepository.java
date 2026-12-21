
package vn.phuc.pscore.quest;

import vn.phuc.pscore.database.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

/** SQLite storage for daily quest assignments, progress and pending rewards. */
public final class DailyQuestRepository {

    private final DatabaseManager database;

    public DailyQuestRepository(DatabaseManager database) {
        this.database = database;
    }

    public Optional<DailyQuestAssignment> find(
            UUID playerId,
            LocalDate date
    ) {
        String sql = """
                SELECT player_uuid, quest_date, quest_key, progress, progress_data,
                       status, assigned_at, completed_at, claimed_at
                FROM daily_quest_assignments
                WHERE player_uuid = ? AND quest_date = ?
                """;

        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setString(1, playerId.toString());
            statement.setString(2, date.toString());

            try (ResultSet result = statement.executeQuery()) {
                return result.next()
                        ? Optional.of(read(result))
                        : Optional.empty();
            }
        } catch (SQLException exception) {
            throw failure(
                    "Could not read daily quest assignment",
                    exception
            );
        }
    }

    public Optional<String> findQuestKey(
            UUID playerId,
            LocalDate date
    ) {
        return find(playerId, date).map(DailyQuestAssignment::questKey);
    }

    public void insertIfAbsent(
            UUID playerId,
            LocalDate date,
            String questKey
    ) {
        String sql = """
                INSERT OR IGNORE INTO daily_quest_assignments
                    (player_uuid, quest_date, quest_key, progress, progress_data,
                     status, assigned_at)
                VALUES (?, ?, ?, 0, '', 'ACTIVE', ?)
                """;

        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setString(1, playerId.toString());
            statement.setString(2, date.toString());
            statement.setString(3, questKey);
            statement.setLong(4, System.currentTimeMillis());
            statement.executeUpdate();
        } catch (SQLException exception) {
            throw failure(
                    "Could not assign daily quest",
                    exception
            );
        }
    }

    public synchronized DailyQuestAssignment increment(
            UUID playerId,
            LocalDate date,
            int amount,
            int goal
    ) {
        Optional<DailyQuestAssignment> current = find(playerId, date);

        if (current.isEmpty()
                || current.get().status() != DailyQuestAssignment.Status.ACTIVE) {
            return current.orElse(null);
        }

        DailyQuestAssignment old = current.get();
        int updated = Math.min(
                goal,
                old.progress() + Math.max(0, amount)
        );
        boolean completed = updated >= goal;

        updateProgress(
                playerId,
                date,
                updated,
                old.progressData(),
                completed
        );

        return find(playerId, date).orElse(null);
    }

    public synchronized DailyQuestAssignment addUnique(
            UUID playerId,
            LocalDate date,
            String uniqueValue,
            int goal
    ) {
        if (uniqueValue == null || uniqueValue.isBlank()) {
            return find(playerId, date).orElse(null);
        }

        Optional<DailyQuestAssignment> current = find(playerId, date);
        if (current.isEmpty()
                || current.get().status() != DailyQuestAssignment.Status.ACTIVE) {
            return current.orElse(null);
        }

        DailyQuestAssignment old = current.get();
        String[] values = old.progressData().isBlank()
                ? new String[0]
                : old.progressData().split("\\|");

        for (String value : values) {
            if (value.equals(uniqueValue)) {
                return old;
            }
        }

        String nextData = old.progressData().isBlank()
                ? uniqueValue
                : old.progressData() + "|" + uniqueValue;

        int nextProgress = Math.min(goal, old.progress() + 1);

        updateProgress(
                playerId,
                date,
                nextProgress,
                nextData,
                nextProgress >= goal
        );

        return find(playerId, date).orElse(null);
    }

    private void updateProgress(
            UUID playerId,
            LocalDate date,
            int progress,
            String progressData,
            boolean completed
    ) {
        String sql = """
                UPDATE daily_quest_assignments
                SET progress = ?, progress_data = ?,
                    status = ?, completed_at = CASE
                        WHEN ? = 1 AND completed_at IS NULL THEN ?
                        ELSE completed_at END
                WHERE player_uuid = ? AND quest_date = ? AND status = 'ACTIVE'
                """;

        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setInt(1, progress);
            statement.setString(2, progressData);
            statement.setString(3, completed ? "COMPLETED" : "ACTIVE");
            statement.setInt(4, completed ? 1 : 0);
            statement.setLong(5, System.currentTimeMillis());
            statement.setString(6, playerId.toString());
            statement.setString(7, date.toString());
            statement.executeUpdate();
        } catch (SQLException exception) {
            throw failure(
                    "Could not update daily quest progress",
                    exception
            );
        }
    }

    public Optional<DailyQuestAssignment> findOldestPendingReward(
            UUID playerId
    ) {
        String sql = """
                SELECT player_uuid, quest_date, quest_key, progress, progress_data,
                       status, assigned_at, completed_at, claimed_at
                FROM daily_quest_assignments
                WHERE player_uuid = ? AND status = 'COMPLETED'
                ORDER BY quest_date ASC
                LIMIT 1
                """;

        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setString(1, playerId.toString());

            try (ResultSet result = statement.executeQuery()) {
                return result.next()
                        ? Optional.of(read(result))
                        : Optional.empty();
            }
        } catch (SQLException exception) {
            throw failure(
                    "Could not find pending daily quest reward",
                    exception
            );
        }
    }

    public int countPendingRewards(UUID playerId) {
        String sql = """
                SELECT COUNT(*)
                FROM daily_quest_assignments
                WHERE player_uuid = ? AND status = 'COMPLETED'
                """;

        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setString(1, playerId.toString());

            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? result.getInt(1) : 0;
            }
        } catch (SQLException exception) {
            throw failure(
                    "Could not count pending quest rewards",
                    exception
            );
        }
    }

    public boolean markClaimed(DailyQuestAssignment assignment) {
        String sql = """
                UPDATE daily_quest_assignments
                SET status = 'CLAIMED', claimed_at = ?
                WHERE player_uuid = ? AND quest_date = ? AND status = 'COMPLETED'
                """;

        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setLong(1, System.currentTimeMillis());
            statement.setString(2, assignment.playerUuid());
            statement.setString(3, assignment.questDate().toString());

            return statement.executeUpdate() == 1;
        } catch (SQLException exception) {
            throw failure(
                    "Could not mark daily quest reward as claimed",
                    exception
            );
        }
    }

    private DailyQuestAssignment read(ResultSet result) throws SQLException {
        long completed = result.getLong("completed_at");
        Long completedAt = result.wasNull() ? null : completed;

        long claimed = result.getLong("claimed_at");
        Long claimedAt = result.wasNull() ? null : claimed;

        return new DailyQuestAssignment(
                result.getString("player_uuid"),
                LocalDate.parse(result.getString("quest_date")),
                result.getString("quest_key"),
                result.getInt("progress"),
                result.getString("progress_data"),
                DailyQuestAssignment.Status.valueOf(
                        result.getString("status")
                ),
                result.getLong("assigned_at"),
                completedAt,
                claimedAt
        );
    }

    private IllegalStateException failure(
            String message,
            SQLException cause
    ) {
        return new IllegalStateException(
                message + ": " + cause.getMessage(),
                cause
        );
    }
}
