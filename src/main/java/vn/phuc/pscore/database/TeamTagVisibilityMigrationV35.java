
package vn.phuc.pscore.database;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/** Adds a cluster-specific switch for displaying a player's Team tag. */
public final class TeamTagVisibilityMigrationV35 implements Migration {

    @Override
    public int getVersion() {
        return 35;
    }

    @Override
    public String getDescription() {
        return "Cluster-specific Team tag visibility preference";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        if (!tableExists(connection, "player_cluster_settings")) {
            throw new SQLException("Required table player_cluster_settings is missing.");
        }
        if (columnExists(connection, "player_cluster_settings", "show_team_tag")) {
            return;
        }
        try (Statement statement = connection.createStatement()) {
            statement.execute("ALTER TABLE player_cluster_settings "
                    + "ADD COLUMN show_team_tag INTEGER NOT NULL DEFAULT 1");
        }
    }

    private boolean tableExists(Connection connection, String tableName) throws SQLException {
        try (var statement = connection.prepareStatement(
                "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?")) {
            statement.setString(1, tableName);
            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        }
    }

    private boolean columnExists(Connection connection, String tableName, String columnName)
            throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("PRAGMA table_info(" + tableName + ")")) {
            while (result.next()) {
                if (columnName.equalsIgnoreCase(result.getString("name"))) {
                    return true;
                }
            }
        }
        return false;
    }
}
