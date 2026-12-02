package vn.phuc.pscore.auction.escrow;

import vn.phuc.pscore.database.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public final class SqliteAuctionEscrowRepository
        implements AuctionEscrowRepository {

    private final DatabaseManager database;

    public SqliteAuctionEscrowRepository(DatabaseManager database) {
        if (database == null) {
            throw new IllegalArgumentException("Database is required.");
        }
        this.database = database;
    }

    @Override
    public void create(AuctionEscrowRecord record) {
        if (record == null) {
            throw new IllegalArgumentException("Escrow record is required.");
        }

        database.getTransactions().execute(connection -> {
            insertJournal(connection, record);
            insertEscrow(connection, record);

            AuctionEscrowRecord stored = findById(
                    connection,
                    record.getEscrowId()
            ).orElseThrow(() -> new IllegalStateException(
                    "Escrow was not persisted."
            ));

            if (!stored.hasSameContents(record)
                    || stored.getState() != record.getState()) {
                throw new IllegalStateException(
                        "Escrow ID already exists with different contents."
                );
            }

            return null;
        });
    }

    private void insertJournal(
            Connection connection,
            AuctionEscrowRecord record
    ) throws SQLException {
        String sql = """
                INSERT OR IGNORE INTO transaction_journal (
                    transaction_id,
                    transaction_type,
                    status,
                    actor_uuid,
                    target_uuid,
                    amount,
                    payload,
                    created_at,
                    updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, record.getTransactionId().toString());
            statement.setString(2, "AUCTION_ESCROW");
            statement.setString(3, "COMMITTED");
            statement.setString(4, record.getOwnerUuid().toString());
            statement.setString(5, null);
            statement.setLong(6, 0L);
            statement.setString(7, record.getEscrowId().toString());
            statement.setLong(8, record.getCreatedAt());
            statement.setLong(9, record.getUpdatedAt());
            statement.executeUpdate();
        }

        String verifySql = """
                SELECT transaction_type, actor_uuid, payload
                FROM transaction_journal
                WHERE transaction_id = ?
                """;

        try (PreparedStatement statement =
                     connection.prepareStatement(verifySql)) {
            statement.setString(1, record.getTransactionId().toString());

            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()
                        || !"AUCTION_ESCROW".equals(
                                result.getString("transaction_type"))
                        || !record.getOwnerUuid().toString().equals(
                                result.getString("actor_uuid"))
                        || !record.getEscrowId().toString().equals(
                                result.getString("payload"))) {
                    throw new IllegalStateException(
                            "Transaction ID is already used by another operation."
                    );
                }
            }
        }
    }

    private void insertEscrow(
            Connection connection,
            AuctionEscrowRecord record
    ) throws SQLException {
        String sql = """
                INSERT OR IGNORE INTO item_escrow (
                    escrow_id,
                    transaction_id,
                    owner_uuid,
                    item_data,
                    item_state,
                    created_at,
                    updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?)
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, record.getEscrowId().toString());
            statement.setString(2, record.getTransactionId().toString());
            statement.setString(3, record.getOwnerUuid().toString());
            statement.setBytes(4, record.getItemData());
            statement.setString(5, record.getState().name());
            statement.setLong(6, record.getCreatedAt());
            statement.setLong(7, record.getUpdatedAt());
            statement.executeUpdate();
        }
    }

    @Override
    public Optional<AuctionEscrowRecord> findById(UUID escrowId) {
        if (escrowId == null) {
            throw new IllegalArgumentException("Escrow ID is required.");
        }

        try (Connection connection = database.getConnection()) {
            return findById(connection, escrowId);
        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not load auction escrow.",
                    exception
            );
        }
    }

    private Optional<AuctionEscrowRecord> findById(
            Connection connection,
            UUID escrowId
    ) throws SQLException {
        String sql = """
                SELECT *
                FROM item_escrow
                WHERE escrow_id = ?
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, escrowId.toString());

            try (ResultSet result = statement.executeQuery()) {
                return result.next()
                        ? Optional.of(mapRecord(result))
                        : Optional.empty();
            }
        }
    }

    @Override
    public Optional<AuctionEscrowRecord> findByTransactionId(
            UUID transactionId
    ) {
        if (transactionId == null) {
            throw new IllegalArgumentException(
                    "Transaction ID is required."
            );
        }

        String sql = """
                SELECT *
                FROM item_escrow
                WHERE transaction_id = ?
                """;

        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setString(1, transactionId.toString());

            try (ResultSet result = statement.executeQuery()) {
                return result.next()
                        ? Optional.of(mapRecord(result))
                        : Optional.empty();
            }
        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not load escrow transaction.",
                    exception
            );
        }
    }

    @Override
    public List<AuctionEscrowRecord> findByOwner(
            UUID ownerUuid,
            AuctionEscrowState state
    ) {
        if (ownerUuid == null || state == null) {
            throw new IllegalArgumentException(
                    "Owner and escrow state are required."
            );
        }

        String sql = """
                SELECT *
                FROM item_escrow
                WHERE owner_uuid = ?
                  AND item_state = ?
                ORDER BY created_at ASC
                """;

        List<AuctionEscrowRecord> records = new ArrayList<>();

        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setString(1, ownerUuid.toString());
            statement.setString(2, state.name());

            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    records.add(mapRecord(result));
                }
            }

            return List.copyOf(records);
        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not load player's escrow items.",
                    exception
            );
        }
    }

    @Override
    public boolean transition(
            UUID escrowId,
            AuctionEscrowState expectedState,
            AuctionEscrowState nextState,
            long updatedAt
    ) {
        if (escrowId == null
                || expectedState == null
                || nextState == null
                || updatedAt < 0) {
            throw new IllegalArgumentException(
                    "Invalid escrow state transition."
            );
        }

        if (!expectedState.canTransitionTo(nextState)) {
            return false;
        }

        String sql = """
                UPDATE item_escrow
                SET item_state = ?,
                    updated_at = ?
                WHERE escrow_id = ?
                  AND item_state = ?
                """;

        return database.getTransactions().execute(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, nextState.name());
                statement.setLong(2, updatedAt);
                statement.setString(3, escrowId.toString());
                statement.setString(4, expectedState.name());

                return statement.executeUpdate() == 1;
            }
        });
    }

    private AuctionEscrowRecord mapRecord(ResultSet result)
            throws SQLException {
        return new AuctionEscrowRecord(
                UUID.fromString(result.getString("escrow_id")),
                UUID.fromString(result.getString("transaction_id")),
                UUID.fromString(result.getString("owner_uuid")),
                result.getBytes("item_data"),
                AuctionEscrowState.valueOf(
                        result.getString("item_state")
                ),
                result.getLong("created_at"),
                result.getLong("updated_at")
        );
    }
      }
