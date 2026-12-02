
package vn.phuc.pscore.role;

import vn.phuc.pscore.database.DatabaseException;
import vn.phuc.pscore.database.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public final class SqliteRoleRepository implements RoleRepository {

    private final DatabaseManager database;

    public SqliteRoleRepository(DatabaseManager database) {
        this.database = Objects.requireNonNull(database);
    }

    @Override
    public Optional<RoleAssignment> find(UUID playerId) {
        Objects.requireNonNull(playerId);

        String sql = """
                SELECT player_uuid, role_id, assigned_by,
                       assigned_at, expires_at
                FROM player_roles
                WHERE player_uuid = ?
                """;

        try (
                Connection connection = database.getConnection();
                PreparedStatement statement =
                        connection.prepareStatement(sql)
        ) {
            statement.setString(1, playerId.toString());

            try (ResultSet result = statement.executeQuery()) {
                return result.next()
                        ? Optional.of(map(result))
                        : Optional.empty();
            }

        } catch (SQLException exception) {
            throw new DatabaseException(
                    "Could not load player role.",
                    exception
            );
        }
    }

    @Override
    public void save(RoleAssignment assignment) {
        Objects.requireNonNull(assignment);

        String sql = """
                INSERT INTO player_roles(
                    player_uuid, role_id, assigned_by,
                    assigned_at, expires_at
                ) VALUES(?,?,?,?,?)
                ON CONFLICT(player_uuid) DO UPDATE SET
                    role_id = excluded.role_id,
                    assigned_by = excluded.assigned_by,
                    assigned_at = excluded.assigned_at,
                    expires_at = excluded.expires_at
                """;

        try (
                Connection connection = database.getConnection();
                PreparedStatement statement =
                        connection.prepareStatement(sql)
        ) {
            statement.setString(
                    1,
                    assignment.playerId().toString()
            );
            statement.setString(2, assignment.roleId());

            if (assignment.assignedBy() == null) {
                statement.setNull(3, Types.VARCHAR);
            } else {
                statement.setString(
                        3,
                        assignment.assignedBy().toString()
                );
            }

            statement.setLong(
                    4,
                    assignment.assignedAt().getEpochSecond()
            );

            if (assignment.expiresAt() == null) {
                statement.setNull(5, Types.BIGINT);
            } else {
                statement.setLong(
                        5,
                        assignment.expiresAt().getEpochSecond()
                );
            }

            statement.executeUpdate();

        } catch (SQLException exception) {
            throw new DatabaseException(
                    "Could not save player role.",
                    exception
            );
        }
    }

    @Override
    public boolean delete(UUID playerId) {
        Objects.requireNonNull(playerId);

        String sql = """
                DELETE FROM player_roles
                WHERE player_uuid = ?
                """;

        try (
                Connection connection = database.getConnection();
                PreparedStatement statement =
                        connection.prepareStatement(sql)
        ) {
            statement.setString(1, playerId.toString());

            return statement.executeUpdate() > 0;

        } catch (SQLException exception) {
            throw new DatabaseException(
                    "Could not remove player role.",
                    exception
            );
        }
    }

    @Override
    public List<RoleAssignment> findExpired(Instant now) {
        Objects.requireNonNull(now);

        String sql = """
                SELECT player_uuid, role_id, assigned_by,
                       assigned_at, expires_at
                FROM player_roles
                WHERE expires_at IS NOT NULL
                  AND expires_at <= ?
                ORDER BY expires_at ASC, player_uuid ASC
                """;

        List<RoleAssignment> assignments = new ArrayList<>();

        try (
                Connection connection = database.getConnection();
                PreparedStatement statement =
                        connection.prepareStatement(sql)
        ) {
            statement.setLong(1, now.getEpochSecond());

            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    assignments.add(map(result));
                }
            }

            return List.copyOf(assignments);

        } catch (SQLException exception) {
            throw new DatabaseException(
                    "Could not load expired player roles.",
                    exception
            );
        }
    }

    private RoleAssignment map(ResultSet result)
            throws SQLException {

        String assignedByValue = result.getString("assigned_by");

        UUID assignedBy = assignedByValue == null
                ? null
                : UUID.fromString(assignedByValue);

        long expiresAtValue = result.getLong("expires_at");

        Instant expiresAt = result.wasNull()
                ? null
                : Instant.ofEpochSecond(expiresAtValue);

        return new RoleAssignment(
                UUID.fromString(result.getString("player_uuid")),
                result.getString("role_id"),
                assignedBy,
                Instant.ofEpochSecond(
                        result.getLong("assigned_at")
                ),
                expiresAt
        );
    }
}
