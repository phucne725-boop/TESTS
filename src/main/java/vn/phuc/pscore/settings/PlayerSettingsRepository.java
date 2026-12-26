package vn.phuc.pscore.settings;

import vn.phuc.pscore.database.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** SQLite repository for personal settings in one cluster. */
public final class PlayerSettingsRepository {

    private final DatabaseManager database;

    public PlayerSettingsRepository(DatabaseManager database) {
        this.database = database;
    }

    public Optional<PlayerSettings> load(UUID playerId) {
        return load(playerId, ClusterContextAccess.clusterKey(playerId));
    }

    public Optional<PlayerSettings> load(UUID playerId, String clusterId) {
        String sql = """
                SELECT mob_spawning_enabled,
                       monster_spawning_enabled,
                       quick_buy_enabled,
                       scoreboard_enabled,
                       night_vision_enabled,
                       tp_auto_enabled,
                       receive_tpa_requests,
                       receive_tpahere_requests,
                       show_team_tag
                FROM player_cluster_settings
                WHERE player_uuid = ? AND cluster_id = ?
                """;

        try (Connection connection = database.getConnection()) {
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, playerId.toString());
                statement.setString(2, clusterId);

                try (ResultSet result = statement.executeQuery()) {
                    if (!result.next()) {
                        return Optional.empty();
                    }

                    Set<String> disabledEggs = loadDisabledEggs(
                            connection,
                            playerId,
                            clusterId
                    );

                    return Optional.of(new PlayerSettings(
                            playerId,
                            result.getInt("mob_spawning_enabled") != 0,
                            result.getInt("monster_spawning_enabled") != 0,
                            result.getInt("quick_buy_enabled") != 0,
                            result.getInt("scoreboard_enabled") != 0,
                            result.getInt("night_vision_enabled") != 0,
                            disabledEggs,
                            result.getInt("tp_auto_enabled") != 0,
                            result.getInt("receive_tpa_requests") != 0,
                            result.getInt("receive_tpahere_requests") != 0,
                            result.getInt("show_team_tag") != 0
                    ));
                }
            }
        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not load settings for " + playerId + " in " + clusterId,
                    exception
            );
        }
    }

    private Set<String> loadDisabledEggs(
            Connection connection,
            UUID playerId,
            String clusterId
    ) throws SQLException {
        Set<String> result = new HashSet<>();
        String sql = """
                SELECT egg_material
                FROM player_cluster_spawn_egg_rules
                WHERE player_uuid = ? AND cluster_id = ? AND disabled = 1
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, playerId.toString());
            statement.setString(2, clusterId);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    result.add(rows.getString("egg_material"));
                }
            }
        }
        return result;
    }

    public void save(PlayerSettings settings) {
        save(settings, ClusterContextAccess.clusterKey(settings.playerId()));
    }

    public void save(PlayerSettings settings, String clusterId) {
        String upsertSettings = """
                INSERT INTO player_cluster_settings (
                    player_uuid, cluster_id,
                    mob_spawning_enabled, monster_spawning_enabled,
                    quick_buy_enabled, scoreboard_enabled, night_vision_enabled,
                    tp_auto_enabled, receive_tpa_requests, receive_tpahere_requests,
                    show_team_tag, updated_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(player_uuid, cluster_id) DO UPDATE SET
                    mob_spawning_enabled = excluded.mob_spawning_enabled,
                    monster_spawning_enabled = excluded.monster_spawning_enabled,
                    quick_buy_enabled = excluded.quick_buy_enabled,
                    scoreboard_enabled = excluded.scoreboard_enabled,
                    night_vision_enabled = excluded.night_vision_enabled,
                    tp_auto_enabled = excluded.tp_auto_enabled,
                    receive_tpa_requests = excluded.receive_tpa_requests,
                    receive_tpahere_requests = excluded.receive_tpahere_requests,
                    show_team_tag = excluded.show_team_tag,
                    updated_at = excluded.updated_at
                """;
        String deleteEggRules = """
                DELETE FROM player_cluster_spawn_egg_rules
                WHERE player_uuid = ? AND cluster_id = ?
                """;
        String insertEggRule = """
                INSERT INTO player_cluster_spawn_egg_rules (
                    player_uuid, cluster_id, egg_material, disabled
                ) VALUES (?, ?, ?, 1)
                """;

        try (Connection connection = database.getConnection()) {
            boolean originalAutoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement statement = connection.prepareStatement(upsertSettings)) {
                    statement.setString(1, settings.playerId().toString());
                    statement.setString(2, clusterId);
                    statement.setInt(3, settings.mobSpawningEnabled() ? 1 : 0);
                    statement.setInt(4, settings.monsterSpawningEnabled() ? 1 : 0);
                    statement.setInt(5, settings.quickBuyEnabled() ? 1 : 0);
                    statement.setInt(6, settings.scoreboardEnabled() ? 1 : 0);
                    statement.setInt(7, settings.nightVisionEnabled() ? 1 : 0);
                    statement.setInt(8, settings.tpAutoEnabled() ? 1 : 0);
                    statement.setInt(9, settings.receiveTpaRequests() ? 1 : 0);
                    statement.setInt(10, settings.receiveTpahereRequests() ? 1 : 0);
                    statement.setInt(11, settings.teamTagVisible() ? 1 : 0);
                    statement.setLong(12, System.currentTimeMillis());
                    statement.executeUpdate();
                }

                try (PreparedStatement statement = connection.prepareStatement(deleteEggRules)) {
                    statement.setString(1, settings.playerId().toString());
                    statement.setString(2, clusterId);
                    statement.executeUpdate();
                }

                try (PreparedStatement statement = connection.prepareStatement(insertEggRule)) {
                    for (String egg : settings.disabledSpawnEggs()) {
                        statement.setString(1, settings.playerId().toString());
                        statement.setString(2, clusterId);
                        statement.setString(3, egg);
                        statement.addBatch();
                    }
                    statement.executeBatch();
                }
                connection.commit();
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            } finally {
                connection.setAutoCommit(originalAutoCommit);
            }
        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not save settings for " + settings.playerId()
                            + " in " + clusterId,
                    exception
            );
        }
    }
}
