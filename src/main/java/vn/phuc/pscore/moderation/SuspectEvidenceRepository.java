package vn.phuc.pscore.moderation;

import vn.phuc.pscore.database.DatabaseException;
import vn.phuc.pscore.database.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** SQLite persistence for Anti-Cheat evidence. */
public final class SuspectEvidenceRepository {

    private final DatabaseManager database;

    public SuspectEvidenceRepository(DatabaseManager database) {
        this.database = database;
    }

    public void save(
            UUID uuid,
            String name,
            String world,
            String reason,
            String detail,
            int weight,
            long detectedAt
    ) {
        String sql = """
                INSERT INTO suspect_evidence (
                    player_uuid,
                    player_name,
                    world_name,
                    reason,
                    detail,
                    weight,
                    detected_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """;

        try (Connection connection = database.getConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setString(1, uuid.toString());
            statement.setString(2, name);
            statement.setString(3, world);
            statement.setString(4, reason);
            statement.setString(
                    5,
                    detail == null ? "" : detail
            );
            statement.setInt(6, Math.max(1, weight));
            statement.setLong(7, detectedAt);

            statement.executeUpdate();

        } catch (SQLException exception) {
            throw new DatabaseException(
                    "Could not save Anti-Cheat evidence.",
                    exception
            );
        }
    }

    public List<EvidenceRecord> loadRecent(long sinceMillis) {
        String sql = """
                SELECT
                    player_uuid,
                    player_name,
                    world_name,
                    reason,
                    detail,
                    weight,
                    detected_at
                FROM (
                    SELECT
                        player_uuid,
                        player_name,
                        world_name,
                        reason,
                        detail,
                        weight,
                        detected_at
                    FROM suspect_evidence
                    WHERE detected_at >= ?
                    ORDER BY detected_at DESC
                    LIMIT 20000
                )
                ORDER BY detected_at ASC
                """;

        List<EvidenceRecord> records = new ArrayList<>();

        try (Connection connection = database.getConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setLong(1, sinceMillis);

            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    records.add(
                            new EvidenceRecord(
                                    UUID.fromString(
                                            result.getString("player_uuid")
                                    ),
                                    result.getString("player_name"),
                                    result.getString("world_name"),
                                    result.getString("reason"),
                                    result.getString("detail"),
                                    result.getInt("weight"),
                                    result.getLong("detected_at")
                            )
                    );
                }
            }

            return records;

        } catch (SQLException exception) {
            throw new DatabaseException(
                    "Could not load Anti-Cheat evidence.",
                    exception
            );
        }
    }

    public int deleteOlderThan(long beforeMillis) {
        try (Connection connection = database.getConnection();
             PreparedStatement statement =
                     connection.prepareStatement(
                             "DELETE FROM suspect_evidence WHERE detected_at < ?"
                     )) {

            statement.setLong(1, beforeMillis);
            return statement.executeUpdate();

        } catch (SQLException exception) {
            throw new DatabaseException(
                    "Could not prune Anti-Cheat evidence.",
                    exception
            );
        }
    }

    public record EvidenceRecord(
            UUID uuid,
            String name,
            String world,
            String reason,
            String detail,
            int weight,
            long detectedAt
    ) {
    }
        }
