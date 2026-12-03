package vn.phuc.pscore.home;

import vn.phuc.pscore.database.DatabaseException;
import vn.phuc.pscore.database.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public final class SqliteHomeRepository implements HomeRepository {

    private final DatabaseManager database;

    public SqliteHomeRepository(DatabaseManager database) {
        this.database = Objects.requireNonNull(database);
    }

    @Override
    public Optional<HomeLocation> find(
            UUID playerId,
            String homeKey
    ) {
        Objects.requireNonNull(playerId);
        Objects.requireNonNull(homeKey);

        String sql = """
                SELECT player_uuid, home_key, world_uuid,
                       world_name, x, y, z, yaw, pitch, created_at
                FROM player_homes
                WHERE player_uuid = ? AND home_key = ?
                """;

        try (
                Connection connection = database.getConnection();
                PreparedStatement statement =
                        connection.prepareStatement(sql)
        ) {
            statement.setString(1, playerId.toString());
            statement.setString(2, homeKey);

            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    return Optional.empty();
                }

                return Optional.of(map(result));
            }

        } catch (SQLException exception) {
            throw new DatabaseException(
                    "Could not load player home.",
                    exception
            );
        }
    }

    @Override
    public List<HomeLocation> findAll(UUID playerId) {
        Objects.requireNonNull(playerId);

        String sql = """
                SELECT player_uuid, home_key, world_uuid,
                       world_name, x, y, z, yaw, pitch, created_at
                FROM player_homes
                WHERE player_uuid = ?
                ORDER BY home_key ASC
                """;

        List<HomeLocation> homes = new ArrayList<>();

        try (
                Connection connection = database.getConnection();
                PreparedStatement statement =
                        connection.prepareStatement(sql)
        ) {
            statement.setString(1, playerId.toString());

            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    homes.add(map(result));
                }
            }

            return List.copyOf(homes);

        } catch (SQLException exception) {
            throw new DatabaseException(
                    "Could not load player homes.",
                    exception
            );
        }
    }

    @Override
    public void save(HomeLocation home) {
        Objects.requireNonNull(home);

        String sql = """
                INSERT INTO player_homes(
                    player_uuid, home_key, world_uuid, world_name,
                    x, y, z, yaw, pitch, created_at
                )
                VALUES(?,?,?,?,?,?,?,?,?,?)
                ON CONFLICT(player_uuid, home_key) DO UPDATE SET
                    world_uuid = excluded.world_uuid,
                    world_name = excluded.world_name,
                    x = excluded.x,
                    y = excluded.y,
                    z = excluded.z,
                    yaw = excluded.yaw,
                    pitch = excluded.pitch,
                    created_at = excluded.created_at
                """;

        try (
                Connection connection = database.getConnection();
                PreparedStatement statement =
                        connection.prepareStatement(sql)
        ) {
            statement.setString(1, home.playerId().toString());
            statement.setString(2, home.homeKey());
            statement.setString(3, home.worldId().toString());
            statement.setString(4, home.worldName());
            statement.setDouble(5, home.x());
            statement.setDouble(6, home.y());
            statement.setDouble(7, home.z());
            statement.setFloat(8, home.yaw());
            statement.setFloat(9, home.pitch());
            statement.setLong(10, home.createdAt().getEpochSecond());

            statement.executeUpdate();

        } catch (SQLException exception) {
            throw new DatabaseException(
                    "Could not save player home.",
                    exception
            );
        }
    }

    @Override
    public boolean delete(
            UUID playerId,
            String homeKey
    ) {
        Objects.requireNonNull(playerId);
        Objects.requireNonNull(homeKey);

        String sql = """
                DELETE FROM player_homes
                WHERE player_uuid = ? AND home_key = ?
                """;

        try (
                Connection connection = database.getConnection();
                PreparedStatement statement =
                        connection.prepareStatement(sql)
        ) {
            statement.setString(1, playerId.toString());
            statement.setString(2, homeKey);

            return statement.executeUpdate() > 0;

        } catch (SQLException exception) {
            throw new DatabaseException(
                    "Could not delete player home.",
                    exception
            );
        }
    }

    @Override
    public boolean rename(
            UUID playerId,
            String oldKey,
            String newKey
    ) {
        Objects.requireNonNull(playerId);
        Objects.requireNonNull(oldKey);
        Objects.requireNonNull(newKey);

        String sql = """
                UPDATE player_homes
                SET home_key = ?
                WHERE player_uuid = ?
                  AND home_key = ?
                  AND NOT EXISTS (
                      SELECT 1
                      FROM player_homes existing
                      WHERE existing.player_uuid = ?
                        AND existing.home_key = ?
                  )
                """;

        try (
                Connection connection = database.getConnection();
                PreparedStatement statement =
                        connection.prepareStatement(sql)
        ) {
            statement.setString(1, newKey);
            statement.setString(2, playerId.toString());
            statement.setString(3, oldKey);
            statement.setString(4, playerId.toString());
            statement.setString(5, newKey);

            return statement.executeUpdate() > 0;

        } catch (SQLException exception) {
            throw new DatabaseException(
                    "Could not rename player home.",
                    exception
            );
        }
    }

    @Override
    public int count(UUID playerId) {
        Objects.requireNonNull(playerId);

        String sql = """
                SELECT COUNT(*)
                FROM player_homes
                WHERE player_uuid = ?
                """;

        try (
                Connection connection = database.getConnection();
                PreparedStatement statement =
                        connection.prepareStatement(sql)
        ) {
            statement.setString(1, playerId.toString());

            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? result.getInt(1) : 0;
            }

        } catch (SQLException exception) {
            throw new DatabaseException(
                    "Could not count player homes.",
                    exception
            );
        }
    }

    private HomeLocation map(ResultSet result) throws SQLException {
        return new HomeLocation(
                UUID.fromString(result.getString("player_uuid")),
                result.getString("home_key"),
                UUID.fromString(result.getString("world_uuid")),
                result.getString("world_name"),
                result.getDouble("x"),
                result.getDouble("y"),
                result.getDouble("z"),
                result.getFloat("yaw"),
                result.getFloat("pitch"),
                java.time.Instant.ofEpochSecond(
                        result.getLong("created_at")
                )
        );
    }
    }
