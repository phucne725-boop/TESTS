package vn.phuc.pscore.team;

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

/** SQLite persistence for teams. Every lookup and mutation is cluster-scoped. */
public final class TeamRepository {

    public enum MemberRole {
        OWNER,
        DEPUTY,
        MEMBER
    }

    public record Team(
            String clusterId,
            String teamId,
            String name,
            String color,
            UUID ownerId,
            long createdAt
    ) {
    }

    public record Member(
            UUID playerId,
            String playerName,
            MemberRole role,
            long joinedAt
    ) {
    }

    private final DatabaseManager database;

    public TeamRepository(DatabaseManager database) {
        this.database = Objects.requireNonNull(database, "database");
    }

    public Team create(String clusterId, String name, String color, UUID ownerId,
                       String ownerName) {
        Objects.requireNonNull(ownerId, "ownerId");
        long now = System.currentTimeMillis();
        String teamId = UUID.randomUUID().toString();
        String normalizedCluster = normalizeCluster(clusterId);

        try (Connection connection = database.getConnection()) {
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement team = connection.prepareStatement("""
                        INSERT INTO cluster_teams (
                            cluster_id, team_id, team_name, color, owner_uuid,
                            created_at, updated_at
                        ) VALUES (?, ?, ?, ?, ?, ?, ?)
                        """)) {
                    team.setString(1, normalizedCluster);
                    team.setString(2, teamId);
                    team.setString(3, name);
                    team.setString(4, color);
                    team.setString(5, ownerId.toString());
                    team.setLong(6, now);
                    team.setLong(7, now);
                    team.executeUpdate();
                }

                insertMember(connection, normalizedCluster, teamId, ownerId,
                        ownerName, MemberRole.OWNER, now);
                connection.commit();
            } catch (SQLException exception) {
                connection.rollback();
                throw exception;
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not create team.", exception);
        }

        return findById(normalizedCluster, teamId).orElseThrow(
                () -> new IllegalStateException("Created team could not be read back.")
        );
    }

    public Optional<Team> findByPlayer(String clusterId, UUID playerId) {
        String sql = """
                SELECT t.cluster_id, t.team_id, t.team_name, t.color,
                       t.owner_uuid, t.created_at
                FROM cluster_teams t
                JOIN cluster_team_members m
                  ON m.cluster_id = t.cluster_id AND m.team_id = t.team_id
                WHERE m.cluster_id = ? AND m.player_uuid = ?
                """;
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, normalizeCluster(clusterId));
            statement.setString(2, playerId.toString());
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(readTeam(result)) : Optional.empty();
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not find player's team.", exception);
        }
    }

    public Optional<Team> findById(String clusterId, String teamId) {
        String sql = """
                SELECT cluster_id, team_id, team_name, color, owner_uuid, created_at
                FROM cluster_teams WHERE cluster_id = ? AND team_id = ?
                """;
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, normalizeCluster(clusterId));
            statement.setString(2, teamId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(readTeam(result)) : Optional.empty();
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not find team.", exception);
        }
    }

    public Optional<Member> findMember(String clusterId, String teamId, UUID playerId) {
        String sql = """
                SELECT player_uuid, player_name, member_role, joined_at
                FROM cluster_team_members
                WHERE cluster_id = ? AND team_id = ? AND player_uuid = ?
                """;
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, normalizeCluster(clusterId));
            statement.setString(2, teamId);
            statement.setString(3, playerId.toString());
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(readMember(result)) : Optional.empty();
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not find team member.", exception);
        }
    }

    public List<Member> listMembers(String clusterId, String teamId) {
        String sql = """
                SELECT player_uuid, player_name, member_role, joined_at
                FROM cluster_team_members
                WHERE cluster_id = ? AND team_id = ?
                ORDER BY CASE member_role
                    WHEN 'OWNER' THEN 0 WHEN 'DEPUTY' THEN 1 ELSE 2 END,
                    joined_at ASC, player_name COLLATE NOCASE ASC
                """;
        List<Member> members = new ArrayList<>();
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, normalizeCluster(clusterId));
            statement.setString(2, teamId);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    members.add(readMember(result));
                }
            }
            return List.copyOf(members);
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not list team members.", exception);
        }
    }

    public boolean addMember(String clusterId, String teamId, UUID playerId,
                             String playerName) {
        String cluster = normalizeCluster(clusterId);
        try (Connection connection = database.getConnection()) {
            connection.setAutoCommit(false);
            try {
                long now = System.currentTimeMillis();
                insertMember(connection, cluster, teamId, playerId, playerName,
                        MemberRole.MEMBER, now);
                connection.commit();
                return true;
            } catch (SQLException exception) {
                connection.rollback();
                if (isConstraintViolation(exception)) {
                    return false;
                }
                throw exception;
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not add team member.", exception);
        }
    }

    public boolean rename(String clusterId, String teamId, String newName) {
        String sql = """
                UPDATE cluster_teams SET team_name = ?, updated_at = ?
                WHERE cluster_id = ? AND team_id = ?
                """;
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, newName);
            statement.setLong(2, System.currentTimeMillis());
            statement.setString(3, normalizeCluster(clusterId));
            statement.setString(4, teamId);
            return statement.executeUpdate() == 1;
        } catch (SQLException exception) {
            if (isConstraintViolation(exception)) {
                return false;
            }
            throw new IllegalStateException("Could not rename team.", exception);
        }
    }

    public void changeColor(String clusterId, String teamId, String color) {
        updateTeamField(clusterId, teamId, "color", color);
    }

    private void updateTeamField(String clusterId, String teamId,
                                 String field, String value) {
        if (!field.equals("color")) {
            throw new IllegalArgumentException("Unsupported team field.");
        }
        String sql = "UPDATE cluster_teams SET color = ?, updated_at = ? "
                + "WHERE cluster_id = ? AND team_id = ?";
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, value);
            statement.setLong(2, System.currentTimeMillis());
            statement.setString(3, normalizeCluster(clusterId));
            statement.setString(4, teamId);
            statement.executeUpdate();
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not update team color.", exception);
        }
    }

    public void promoteDeputy(String clusterId, String teamId, UUID playerId) {
        try (Connection connection = database.getConnection()) {
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement demote = connection.prepareStatement("""
                        UPDATE cluster_team_members SET member_role = 'MEMBER'
                        WHERE cluster_id = ? AND team_id = ? AND member_role = 'DEPUTY'
                        """)) {
                    demote.setString(1, normalizeCluster(clusterId));
                    demote.setString(2, teamId);
                    demote.executeUpdate();
                }
                try (PreparedStatement promote = connection.prepareStatement("""
                        UPDATE cluster_team_members SET member_role = 'DEPUTY'
                        WHERE cluster_id = ? AND team_id = ? AND player_uuid = ?
                          AND member_role = 'MEMBER'
                        """)) {
                    promote.setString(1, normalizeCluster(clusterId));
                    promote.setString(2, teamId);
                    promote.setString(3, playerId.toString());
                    if (promote.executeUpdate() != 1) {
                        throw new SQLException("Target is not a regular team member.");
                    }
                }
                connection.commit();
            } catch (SQLException exception) {
                connection.rollback();
                throw exception;
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not promote team deputy.", exception);
        }
    }

    public void transferOwner(String clusterId, String teamId, UUID currentOwner,
                              UUID newOwner) {
        try (Connection connection = database.getConnection()) {
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement updateTeam = connection.prepareStatement("""
                        UPDATE cluster_teams SET owner_uuid = ?, updated_at = ?
                        WHERE cluster_id = ? AND team_id = ? AND owner_uuid = ?
                        """)) {
                    updateTeam.setString(1, newOwner.toString());
                    updateTeam.setLong(2, System.currentTimeMillis());
                    updateTeam.setString(3, normalizeCluster(clusterId));
                    updateTeam.setString(4, teamId);
                    updateTeam.setString(5, currentOwner.toString());
                    if (updateTeam.executeUpdate() != 1) {
                        throw new SQLException("Team owner changed before transfer.");
                    }
                }
                try (PreparedStatement oldOwner = connection.prepareStatement("""
                        UPDATE cluster_team_members SET member_role = 'DEPUTY'
                        WHERE cluster_id = ? AND team_id = ? AND player_uuid = ?
                        """)) {
                    oldOwner.setString(1, normalizeCluster(clusterId));
                    oldOwner.setString(2, teamId);
                    oldOwner.setString(3, currentOwner.toString());
                    oldOwner.executeUpdate();
                }
                try (PreparedStatement newOwnerStatement = connection.prepareStatement("""
                        UPDATE cluster_team_members SET member_role = 'OWNER'
                        WHERE cluster_id = ? AND team_id = ? AND player_uuid = ?
                        """)) {
                    newOwnerStatement.setString(1, normalizeCluster(clusterId));
                    newOwnerStatement.setString(2, teamId);
                    newOwnerStatement.setString(3, newOwner.toString());
                    if (newOwnerStatement.executeUpdate() != 1) {
                        throw new SQLException("New owner is not a team member.");
                    }
                }
                connection.commit();
            } catch (SQLException exception) {
                connection.rollback();
                throw exception;
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not transfer team ownership.", exception);
        }
    }

    public boolean removeMember(String clusterId, String teamId, UUID playerId) {
        String sql = "DELETE FROM cluster_team_members "
                + "WHERE cluster_id = ? AND team_id = ? AND player_uuid = ?";
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, normalizeCluster(clusterId));
            statement.setString(2, teamId);
            statement.setString(3, playerId.toString());
            return statement.executeUpdate() > 0;
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not remove team member.", exception);
        }
    }

    public void deleteTeam(String clusterId, String teamId) {
        try (Connection connection = database.getConnection()) {
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement chest = connection.prepareStatement(
                        "DELETE FROM cluster_team_chests WHERE cluster_id = ? AND team_id = ?")) {
                    chest.setString(1, normalizeCluster(clusterId));
                    chest.setString(2, teamId);
                    chest.executeUpdate();
                }
                try (PreparedStatement members = connection.prepareStatement(
                        "DELETE FROM cluster_team_members WHERE cluster_id = ? AND team_id = ?")) {
                    members.setString(1, normalizeCluster(clusterId));
                    members.setString(2, teamId);
                    members.executeUpdate();
                }
                try (PreparedStatement team = connection.prepareStatement(
                        "DELETE FROM cluster_teams WHERE cluster_id = ? AND team_id = ?")) {
                    team.setString(1, normalizeCluster(clusterId));
                    team.setString(2, teamId);
                    team.executeUpdate();
                }
                connection.commit();
            } catch (SQLException exception) {
                connection.rollback();
                throw exception;
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not delete empty team.", exception);
        }
    }

    public Optional<byte[]> loadChest(String clusterId, String teamId) {
        String sql = "SELECT contents FROM cluster_team_chests WHERE cluster_id = ? AND team_id = ?";
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, normalizeCluster(clusterId));
            statement.setString(2, teamId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next()
                        ? Optional.ofNullable(result.getBytes("contents"))
                        : Optional.empty();
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not load team chest.", exception);
        }
    }

    public void saveChest(String clusterId, String teamId, byte[] contents) {
        String sql = """
                INSERT INTO cluster_team_chests(cluster_id, team_id, contents, updated_at)
                VALUES (?, ?, ?, ?)
                ON CONFLICT(cluster_id, team_id) DO UPDATE SET
                    contents = excluded.contents,
                    updated_at = excluded.updated_at
                """;
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, normalizeCluster(clusterId));
            statement.setString(2, teamId);
            statement.setBytes(3, contents);
            statement.setLong(4, System.currentTimeMillis());
            statement.executeUpdate();
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not save team chest.", exception);
        }
    }

    private static void insertMember(Connection connection, String clusterId,
                                     String teamId, UUID playerId, String playerName,
                                     MemberRole role, long joinedAt) throws SQLException {
        try (PreparedStatement member = connection.prepareStatement("""
                INSERT INTO cluster_team_members(
                    cluster_id, team_id, player_uuid, player_name, member_role, joined_at
                ) VALUES (?, ?, ?, ?, ?, ?)
                """)) {
            member.setString(1, clusterId);
            member.setString(2, teamId);
            member.setString(3, playerId.toString());
            member.setString(4, playerName);
            member.setString(5, role.name());
            member.setLong(6, joinedAt);
            member.executeUpdate();
        }
    }

    private static Team readTeam(ResultSet result) throws SQLException {
        return new Team(
                result.getString("cluster_id"),
                result.getString("team_id"),
                result.getString("team_name"),
                result.getString("color"),
                UUID.fromString(result.getString("owner_uuid")),
                result.getLong("created_at")
        );
    }

    private static Member readMember(ResultSet result) throws SQLException {
        MemberRole role;
        try {
            role = MemberRole.valueOf(result.getString("member_role"));
        } catch (IllegalArgumentException exception) {
            role = MemberRole.MEMBER;
        }
        return new Member(
                UUID.fromString(result.getString("player_uuid")),
                result.getString("player_name"),
                role,
                result.getLong("joined_at")
        );
    }

    private static boolean isConstraintViolation(SQLException exception) {
        String message = exception.getMessage();
        return message != null && message.toLowerCase(java.util.Locale.ROOT)
                .contains("constraint");
    }

    private static String normalizeCluster(String clusterId) {
        if (clusterId == null || !(clusterId.equalsIgnoreCase("eco")
                || clusterId.equalsIgnoreCase("survival"))) {
            throw new IllegalArgumentException("Unknown cluster: " + clusterId);
        }
        return clusterId.toLowerCase(java.util.Locale.ROOT);
    }
    }
