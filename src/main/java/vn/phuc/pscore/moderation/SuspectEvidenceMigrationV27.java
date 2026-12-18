package vn.phuc.pscore.moderation;

import vn.phuc.pscore.database.Migration;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/** Adds a cluster partition to suspect evidence without deleting V20 rows. */
public final class SuspectEvidenceMigrationV27 implements Migration {

    @Override
    public int getVersion() {
        return 27;
    }

    @Override
    public String getDescription() {
        return "Separate Anti-Cheat evidence by ECO and Survival cluster";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        if (!columnExists(connection, "suspect_evidence", "cluster_id")) {
            try (Statement statement = connection.createStatement()) {
                // Existing records are preserved in a legacy bucket. Their original
                // cluster cannot be determined reliably from a world name alone.
                statement.execute(
                        "ALTER TABLE suspect_evidence "
                                + "ADD COLUMN cluster_id TEXT NOT NULL DEFAULT 'legacy'"
                );
            }
        }

        try (Statement statement = connection.createStatement()) {
            statement.execute(
                    "CREATE INDEX IF NOT EXISTS idx_suspect_evidence_cluster_time "
                            + "ON suspect_evidence(cluster_id, detected_at)"
            );
        }
    }

    private boolean columnExists(
            Connection connection,
            String table,
            String column
    ) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("PRAGMA table_info(" + table + ")")) {
            while (result.next()) {
                if (column.equalsIgnoreCase(result.getString("name"))) {
                    return true;
                }
            }
        }
        return false;
    }
}
