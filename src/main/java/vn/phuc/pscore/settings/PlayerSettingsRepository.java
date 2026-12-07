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

public final class PlayerSettingsRepository {

    private final DatabaseManager database;

    public PlayerSettingsRepository(DatabaseManager database) {
        this.database = database;
    }

    public Optional<PlayerSettings> load(UUID playerId) {
        String sql = """
                SELECT mob_spawning_enabled,
                       monster_spawning_enabled,
                       quick_buy_enabled,
                       scoreboard_enabled,
                       night_vision_enabled,
                       tp_auto_enabled,
                       receive_tpa_requests,
                       receive_tpahere_requests
                FROM player_settings
                WHERE player_uuid = ?
                """;

        try (Connection connection = database.getConnection()) {
            boolean mobSpawningEnabled;
            boolean monsterSpawningEnabled;
            boolean quickBuyEnabled;
            boolean scoreboardEnabled;
            boolean nightVisionEnabled;
            boolean tpAutoEnabled;
            boolean receiveTpaRequests;
            boolean receiveTpahereRequests;

            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, playerId.toString());

                try (ResultSet result = statement.executeQuery()) {
                    if (!result.next()) {
                        return Optional.empty();
                    }

                    mobSpawningEnabled = result.getInt("mob_spawning_enabled") != 0;
                    monsterSpawningEnabled = result.getInt("monster_spawning_enabled") != 0;
                    quickBuyEnabled = result.getInt("quick_buy_enabled") != 0;
                    scoreboardEnabled = result.getInt("scoreboard_enabled") != 0;
                    nightVisionEnabled = result.getInt("night_vision_enabled") != 0;
                    tpAutoEnabled = result.getInt("tp_auto_enabled") != 0;
                    receiveTpaRequests = result.getInt("receive_tpa_requests") != 0;
                    receiveTpahereRequests = result.getInt("receive_tpahere_requests") != 0;
                }
            }

            Set<String> disabledEggs = loadDisabledEggs(
                    connection,
                    playerId
            );

            return Optional.of(new PlayerSettings(
                    playerId,
                    mobSpawningEnabled,
                    monsterSpawningEnabled,
                    quickBuyEnabled,
                    scoreboardEnabled,
                    nightVisionEnabled,
                    disabledEggs,
                    tpAutoEnabled,
                    receiveTpaRequests,
                    receiveTpahereRequests
            ));
        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not load settings for " + playerId,
                    exception
            );
        }
    }

    private Set<String> loadDisabledEggs(
            Connection connection,
            UUID playerId
    ) throws SQLException {
        Set<String> result = new HashSet<>();

        String sql = """
                SELECT egg_material
                FROM player_spawn_egg_rules
                WHERE player_uuid = ?
                  AND disabled = 1
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, playerId.toString());

            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    result.add(rows.getString("egg_material"));
                }
            }
        }

        return result;
    }

    public void save(PlayerSettings settings) {
        String upsertSettings = """
                INSERT INTO player_settings (
                    player_uuid,
                    mob_spawning_enabled,
                    monster_spawning_enabled,
                    quick_buy_enabled,
                    scoreboard_enabled,
                    night_vision_enabled,
                    tp_auto_enabled,
                    receive_tpa_requests,
                    receive_tpahere_requests,
                    updated_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(player_uuid) DO UPDATE SET
                    mob_spawning_enabled = excluded.mob_spawning_enabled,
                    monster_spawning_enabled = excluded.monster_spawning_enabled,
                    quick_buy_enabled = excluded.quick_buy_enabled,
                    scoreboard_enabled = excluded.scoreboard_enabled,
                    night_vision_enabled = excluded.night_vision_enabled,
                    tp_auto_enabled = excluded.tp_auto_enabled,
                    receive_tpa_requests = excluded.receive_tpa_requests,
                    receive_tpahere_requests = excluded.receive_tpahere_requests,
                    updated_at = excluded.updated_at
                """;

        String deleteEggRules = """
                DELETE FROM player_spawn_egg_rules
                WHERE player_uuid = ?
                """;

        String insertEggRule = """
                INSERT INTO player_spawn_egg_rules (
                    player_uuid,
                    egg_material,
                    disabled
                )
                VALUES (?, ?, 1)
                """;

        try (Connection connection = database.getConnection()) {
            boolean originalAutoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);

            try {
                try (PreparedStatement statement = connection.prepareStatement(upsertSettings)) {
                    statement.setString(1, settings.playerId().toString());
                    statement.setInt(2, settings.mobSpawningEnabled() ? 1 : 0);
                    statement.setInt(3, settings.monsterSpawningEnabled() ? 1 : 0);
                    statement.setInt(4, settings.quickBuyEnabled() ? 1 : 0);
                    statement.setInt(5, settings.scoreboardEnabled() ? 1 : 0);
                    statement.setInt(6, settings.nightVisionEnabled() ? 1 : 0);
                    statement.setInt(7, settings.tpAutoEnabled() ? 1 : 0);
                    statement.setInt(8, settings.receiveTpaRequests() ? 1 : 0);
                    statement.setInt(9, settings.receiveTpahereRequests() ? 1 : 0);
                    statement.setLong(10, System.currentTimeMillis());
                    statement.executeUpdate();
                }

                try (PreparedStatement statement = connection.prepareStatement(deleteEggRules)) {
                    statement.setString(1, settings.playerId().toString());
                    statement.executeUpdate();
                }

                try (PreparedStatement statement = connection.prepareStatement(insertEggRule)) {
                    for (String egg : settings.disabledSpawnEggs()) {
                        statement.setString(1, settings.playerId().toString());
                        statement.setString(2, egg);
                        statement.addBatch();
                    }
                    statement.executeBatch();
                }

                connection.commit();
            } catch (SQLException exception) {
                connection.rollback();
                throw exception;
            } finally {
                connection.setAutoCommit(originalAutoCommit);
            }
        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not save settings for " + settings.playerId(),
                    exception
            );
        }
    }
            }
