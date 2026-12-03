package vn.phuc.pscore.database;

import java.sql.Connection;
import java.sql.SQLException;

public final class HomeMigrationV8 implements Migration {

    @Override
    public int getVersion() {
        return 8;
    }

    @Override
    public String getDescription() {
        return "Player homes with legacy schema migration";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        HomeSchemaMigrationSupport.ensureCurrentSchema(connection);
    }
}
