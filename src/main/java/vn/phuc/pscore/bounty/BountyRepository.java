package vn.phuc.pscore.bounty;

import vn.phuc.pscore.database.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public final class BountyRepository {

    private final DatabaseManager database;

    public BountyRepository(DatabaseManager database) {
        this.database = database;
    }

    public Optional<KnownPlayer> findPlayerByName(String name) {
        if (name == null || name.isBlank()) {
            return Optional.empty();
        }

        String sql = """
                SELECT uuid, username
                FROM player_accounts
                WHERE username = ? COLLATE NOCASE
                ORDER BY updated_at DESC
                LIMIT 1
                """;

        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setString(1, name.trim());

            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    return Optional.empty();
                }

                return Optional.of(new KnownPlayer(
                        UUID.fromString(result.getString("uuid")),
                        result.getString("username")
                ));
            }
        } catch (SQLException | IllegalArgumentException exception) {
            throw new IllegalStateException(
                    "Could not find bounty target.",
                    exception
            );
        }
    }

    public Optional<BountyEntry> find(UUID targetId) {
        try (Connection connection = database.getConnection()) {
            return Optional.ofNullable(find(connection, targetId));
        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not load bounty.",
                    exception
            );
        }
    }

    BountyEntry find(
            Connection connection,
            UUID targetId
    ) throws SQLException {
        String sql = """
                SELECT target_uuid, target_name, amount, created_at, updated_at
                FROM player_bounties
                WHERE target_uuid = ?
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, targetId.toString());

            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? map(result) : null;
            }
        }
    }

    BountyEntry add(
            Connection connection,
            UUID targetId,
            String targetName,
            long amount,
            long timestamp
    ) throws SQLException {
        BountyEntry current = find(connection, targetId);

        if (current == null) {
            String insert = """
                    INSERT INTO player_bounties
                        (target_uuid, target_name, amount, created_at, updated_at)
                    VALUES (?, ?, ?, ?, ?)
                    """;

            try (PreparedStatement statement = connection.prepareStatement(insert)) {
                statement.setString(1, targetId.toString());
                statement.setString(2, targetName);
                statement.setLong(3, amount);
                statement.setLong(4, timestamp);
                statement.setLong(5, timestamp);
                statement.executeUpdate();
            }

            return new BountyEntry(
                    targetId,
                    targetName,
                    amount,
                    timestamp,
                    timestamp
            );
        }

        long newAmount = Math.addExact(current.amount(), amount);

        String update = """
                UPDATE player_bounties
                SET target_name = ?, amount = ?, updated_at = ?
                WHERE target_uuid = ?
                """;

        try (PreparedStatement statement = connection.prepareStatement(update)) {
            statement.setString(1, targetName);
            statement.setLong(2, newAmount);
            statement.setLong(3, timestamp);
            statement.setString(4, targetId.toString());
            statement.executeUpdate();
        }

        return new BountyEntry(
                targetId,
                targetName,
                newAmount,
                current.createdAt(),
                timestamp
        );
    }

    BountyEntry remove(
            Connection connection,
            UUID targetId
    ) throws SQLException {
        BountyEntry current = find(connection, targetId);

        if (current == null) {
            return null;
        }

        try (PreparedStatement statement = connection.prepareStatement(
                "DELETE FROM player_bounties WHERE target_uuid = ?"
        )) {
            statement.setString(1, targetId.toString());

            if (statement.executeUpdate() != 1) {
                return null;
            }
        }

        return current;
    }

    void addContribution(
            Connection connection,
            UUID transactionId,
            UUID targetId,
            UUID contributorId,
            String contributorName,
            long amount,
            long timestamp
    ) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO bounty_contributions (
                    transaction_id, target_uuid, contributor_uuid,
                    contributor_name, amount, status, created_at
                ) VALUES (?, ?, ?, ?, ?, 'ACTIVE', ?)
                """)) {
            statement.setString(1, transactionId.toString());
            statement.setString(2, targetId.toString());
            statement.setString(3, contributorId.toString());
            statement.setString(4, contributorName);
            statement.setLong(5, amount);
            statement.setLong(6, timestamp);
            statement.executeUpdate();
        }
    }

    List<Contribution> activeContributions(
            Connection connection,
            UUID targetId
    ) throws SQLException {
        List<Contribution> contributions = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT transaction_id, contributor_uuid, contributor_name,
                       amount, created_at
                FROM bounty_contributions
                WHERE target_uuid = ? AND status = 'ACTIVE'
                ORDER BY created_at ASC, transaction_id ASC
                """)) {
            statement.setString(1, targetId.toString());
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    contributions.add(new Contribution(
                            UUID.fromString(result.getString("transaction_id")),
                            UUID.fromString(result.getString("contributor_uuid")),
                            result.getString("contributor_name"),
                            result.getLong("amount"),
                            result.getLong("created_at")
                    ));
                }
            }
        }
        return List.copyOf(contributions);
    }

    void markActiveContributions(
            Connection connection,
            UUID targetId,
            String status
    ) throws SQLException {
        if (!status.equals("CLAIMED") && !status.equals("REFUNDED")) {
            throw new IllegalArgumentException("Invalid bounty contribution status.");
        }
        try (PreparedStatement statement = connection.prepareStatement("""
                UPDATE bounty_contributions
                SET status = ?
                WHERE target_uuid = ? AND status = 'ACTIVE'
                """)) {
            statement.setString(1, status);
            statement.setString(2, targetId.toString());
            statement.executeUpdate();
        }
    }

    public List<BountyEntry> top(int limit) {
        if (limit < 1 || limit > 100) {
            throw new IllegalArgumentException(
                    "Bounty top limit must be 1..100."
            );
        }

        String sql = """
                SELECT target_uuid, target_name, amount, created_at, updated_at
                FROM player_bounties
                ORDER BY amount DESC, updated_at ASC,
                         target_name COLLATE NOCASE ASC
                LIMIT ?
                """;

        List<BountyEntry> entries = new ArrayList<>();

        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setInt(1, limit);

            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    entries.add(map(result));
                }
            }

            return List.copyOf(entries);
        } catch (SQLException | IllegalArgumentException exception) {
            throw new IllegalStateException(
                    "Could not load bounty leaderboard.",
                    exception
            );
        }
    }

    private BountyEntry map(ResultSet result) throws SQLException {
        return new BountyEntry(
                UUID.fromString(result.getString("target_uuid")),
                result.getString("target_name"),
                result.getLong("amount"),
                result.getLong("created_at"),
                result.getLong("updated_at")
        );
    }

    public record KnownPlayer(
            UUID playerId,
            String playerName
    ) {
    }

    public record BountyEntry(
            UUID targetId,
            String targetName,
            long amount,
            long createdAt,
            long updatedAt
    ) {
    }

    public record Contribution(
            UUID transactionId,
            UUID contributorId,
            String contributorName,
            long amount,
            long createdAt
    ) {
    }
}
