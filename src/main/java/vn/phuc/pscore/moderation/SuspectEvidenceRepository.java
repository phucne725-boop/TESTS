package vn.phuc.pscore.moderation;

import vn.phuc.pscore.cluster.ClusterId;
import vn.phuc.pscore.database.DatabaseException;
import vn.phuc.pscore.database.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** SQLite persistence for cluster-separated Anti-Cheat evidence. */
public final class SuspectEvidenceRepository {

    private final DatabaseManager database;

    public SuspectEvidenceRepository(DatabaseManager database) {
        this.database = Objects.requireNonNull(database, "database");
    }

    public void save(
            ClusterId cluster,
            UUID uuid,
            String name,
            String world,
            String reason,
            String detail,
            int weight,
            long detectedAt
    ) {
        Objects.requireNonNull(cluster, "cluster");
        Objects.requireNonNull(uuid, "uuid");

        String sql = """
                INSERT INTO suspect_evidence (
                    cluster_id,
                    player_uuid,
                    player_name,
                    world_name,
                    reason,
                    detail,
                    weight,
                    detected_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """;

        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, cluster.key());
            statement.setString(2, uuid.toString());
            statement.setString(3, safe(name));
            statement.setString(4, safe(world));
            statement.setString(5, safe(reason));
            statement.setString(6, safe(detail));
            statement.setInt(7, Math.max(1, Math.min(10, weight)));
            statement.setLong(8, detectedAt);
            statement.executeUpdate();
        } catch (SQLException exception) {
            throw new DatabaseException(
                    "Could not save cluster Anti-Cheat evidence.",
                    exception
            );
        }
    }

    public List<EvidenceRecord> loadRecent(long sinceMillis) {
        String sql = """
                SELECT cluster_id, player_uuid, player_name, world_name,
                       reason, detail, weight, detected_at
                FROM (
                    SELECT cluster_id, player_uuid, player_name, world_name,
                           reason, detail, weight, detected_at
                    FROM suspect_evidence
                    WHERE detected_at >= ?
                    ORDER BY detected_at DESC
                    LIMIT 20000
                )
                ORDER BY detected_at ASC
                """;

        List<EvidenceRecord> records = new ArrayList<>();
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, sinceMillis);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    records.add(new EvidenceRecord(
                            result.getString("cluster_id"),
                            UUID.fromString(result.getString("player_uuid")),
                            result.getString("player_name"),
                            result.getString("world_name"),
                            result.getString("reason"),
                            result.getString("detail"),
                            result.getInt("weight"),
                            result.getLong("detected_at")
                    ));
                }
            }
            return List.copyOf(records);
        } catch (SQLException | IllegalArgumentException exception) {
            throw new DatabaseException(
                    "Could not load cluster Anti-Cheat evidence.",
                    exception
            );
        }
    }

    public int deleteOlderThan(long beforeMillis) {
        // Old V20 rows are tagged 'legacy'. Do not remove them during cluster
        // retention cleanup because their original cluster is not verifiable.
        String sql = "DELETE FROM suspect_evidence "
                + "WHERE detected_at < ? AND cluster_id <> 'legacy'";
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, beforeMillis);
            return statement.executeUpdate();
        } catch (SQLException exception) {
            throw new DatabaseException(
                    "Could not prune Anti-Cheat evidence.",
                    exception
            );
        }
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    public record EvidenceRecord(
            String clusterId,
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
