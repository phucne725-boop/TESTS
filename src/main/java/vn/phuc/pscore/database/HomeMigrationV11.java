package vn.phuc.pscore.database;

import java.sql.Connection;
import java.sql.SQLException;

public final class HomeMigrationV11 implements Migration {

    @Override
    public int getVersion() {
        return 11;
    }

    @Override
    public String getDescription() {
        return "Repair and verify current player homes schema";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        HomeSchemaMigrationSupport.ensureCurrentSchema(connection);
    }
}
