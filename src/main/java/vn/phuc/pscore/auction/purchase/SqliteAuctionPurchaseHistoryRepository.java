package vn.phuc.pscore.auction.purchase;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

public final class SqliteAuctionPurchaseHistoryRepository
        implements AuctionPurchaseHistoryRepository {

    private static final String TABLE =
            "ps_auction_purchase_history";

    private final Supplier<Connection> connectionProvider;

    public SqliteAuctionPurchaseHistoryRepository(
            Supplier<Connection> connectionProvider
    ) {
        this.connectionProvider = Objects.requireNonNull(
                connectionProvider,
                "connectionProvider"
        );
    }

    @Override
    public void initialize() {
        try (Connection connection = openConnection();
             Statement statement = connection.createStatement()) {

            statement.execute("""
                    CREATE TABLE IF NOT EXISTS ps_auction_purchase_history (
                        request_id TEXT PRIMARY KEY,
                        listing_id TEXT NOT NULL,
                        buyer_uuid TEXT NOT NULL,
                        seller_uuid TEXT NOT NULL,
                        item_type TEXT NOT NULL,
                        item_amount INTEGER NOT NULL,
                        price INTEGER NOT NULL,
                        status TEXT NOT NULL,
                        created_at INTEGER NOT NULL,
                        updated_at INTEGER NOT NULL,
                        item_data TEXT NOT NULL DEFAULT '',
                        stage TEXT NOT NULL DEFAULT 'CREATED',
                        rollback_requested INTEGER NOT NULL DEFAULT 0,
                        rollback_stage TEXT NOT NULL DEFAULT 'NONE',
                        last_error TEXT NOT NULL DEFAULT ''
                    )
                    """);

            statement.execute("""
                    CREATE INDEX IF NOT EXISTS idx_ps_auction_history_buyer
                    ON ps_auction_purchase_history(buyer_uuid)
                    """);

            statement.execute("""
                    CREATE INDEX IF NOT EXISTS idx_ps_auction_history_seller
                    ON ps_auction_purchase_history(seller_uuid)
                    """);

            statement.execute("""
                    CREATE INDEX IF NOT EXISTS idx_ps_auction_purchase_pending
                    ON ps_auction_purchase_history(
                        buyer_uuid,
                        status,
                        created_at
                    )
                    """);

        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not initialize auction purchase history.",
                    exception
            );
        }
    }

    @Override
    public boolean insertIfAbsent(AuctionPurchaseRecord record) {
        Objects.requireNonNull(record, "record");

        String sql = """
                INSERT OR IGNORE INTO ps_auction_purchase_history (
                    request_id,
                    listing_id,
                    buyer_uuid,
                    seller_uuid,
                    item_type,
                    item_amount,
                    price,
                    status,
                    created_at,
                    updated_at,
                    item_data,
                    stage,
                    rollback_requested,
                    rollback_stage,
                    last_error
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;

        try (Connection connection = openConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            bindRecord(statement, record);
            return statement.executeUpdate() == 1;

        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not insert auction purchase history.",
                    exception
            );
        }
    }

    @Override
    public boolean update(AuctionPurchaseRecord record) {
        Objects.requireNonNull(record, "record");

        String sql = """
                UPDATE ps_auction_purchase_history
                SET status = ?,
                    stage = ?,
                    rollback_requested = ?,
                    rollback_stage = ?,
                    last_error = ?,
                    updated_at = ?
                WHERE request_id = ?
                """;

        try (Connection connection = openConnection()) {
            boolean previousAutoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);

            try {
                boolean updated;

                try (PreparedStatement statement =
                             connection.prepareStatement(sql)) {
                    statement.setString(1, record.status().name());
                    statement.setString(2, record.stage().name());
                    statement.setInt(
                            3,
                            record.rollbackRequested() ? 1 : 0
                    );
                    statement.setString(
                            4,
                            record.rollbackStage().name()
                    );
                    statement.setString(5, record.lastError());
                    statement.setLong(6, record.updatedAt());
                    statement.setString(
                            7,
                            record.requestId().toString()
                    );

                    updated = statement.executeUpdate() == 1;
                }

                if (updated
                        && record.status() == AuctionPurchaseStatus.SUCCESS) {
                    insertUnifiedHistory(connection, record);
                }

                connection.commit();
                return updated;

            } catch (Exception exception) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackException) {
                    exception.addSuppressed(rollbackException);
                }

                if (exception instanceof SQLException sqlException) {
                    throw sqlException;
                }

                throw new SQLException(
                        "Could not update auction history.",
                        exception
                );

            } finally {
                try {
                    connection.setAutoCommit(previousAutoCommit);
                } catch (SQLException ignored) {
                    // Connection is closed immediately after this method.
                }
            }

        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not update auction purchase history.",
                    exception
            );
        }
    }

    private void insertUnifiedHistory(
            Connection connection,
            AuctionPurchaseRecord record
    ) throws SQLException {
        String sql = """
                INSERT OR IGNORE INTO player_history (
                    history_id,
                    player_uuid,
                    category,
                    title,
                    details,
                    amount,
                    occurred_at
                ) VALUES (?, ?, 'AH', ?, ?, ?, ?)
                """;

        UUID buyerHistoryId = UUID.nameUUIDFromBytes(
                ("pscore-ah-buyer:" + record.requestId())
                        .getBytes(StandardCharsets.UTF_8)
        );

        UUID sellerHistoryId = UUID.nameUUIDFromBytes(
                ("pscore-ah-seller:" + record.requestId())
                        .getBytes(StandardCharsets.UTF_8)
        );

        String itemDescription = record.itemAmount()
                + "x "
                + record.itemType();

        try (PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setString(1, buyerHistoryId.toString());
            statement.setString(2, record.buyerId().toString());
            statement.setString(3, "Mua vật phẩm qua AH");
            statement.setString(
                    4,
                    "Đã mua " + itemDescription
                            + " từ " + record.sellerId()
            );
            statement.setLong(5, record.price());
            statement.setLong(6, record.updatedAt());
            statement.executeUpdate();

            statement.setString(1, sellerHistoryId.toString());
            statement.setString(2, record.sellerId().toString());
            statement.setString(3, "Bán vật phẩm qua AH");
            statement.setString(
                    4,
                    "Đã bán " + itemDescription
                            + " cho " + record.buyerId()
            );
            statement.setLong(5, record.price());
            statement.setLong(6, record.updatedAt());
            statement.executeUpdate();
        }
    }

    @Override
    public Optional<AuctionPurchaseRecord> findByRequestId(
            UUID requestId
    ) {
        Objects.requireNonNull(requestId, "requestId");

        String sql = "SELECT * FROM " + TABLE
                + " WHERE request_id = ?";

        try (Connection connection = openConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setString(1, requestId.toString());

            try (ResultSet result = statement.executeQuery()) {
                return result.next()
                        ? Optional.of(readRecord(result))
                        : Optional.empty();
            }

        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not read auction purchase history.",
                    exception
            );
        }
    }

    @Override
    public List<AuctionPurchaseRecord> findByPlayer(
            UUID playerId,
            int limit,
            int offset
    ) {
        Objects.requireNonNull(playerId, "playerId");
        validatePage(limit, offset);

        String sql = """
                SELECT *
                FROM ps_auction_purchase_history
                WHERE buyer_uuid = ? OR seller_uuid = ?
                ORDER BY created_at DESC, request_id ASC
                LIMIT ? OFFSET ?
                """;

        try (Connection connection = openConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setString(1, playerId.toString());
            statement.setString(2, playerId.toString());
            statement.setInt(3, limit);
            statement.setInt(4, offset);

            return readList(statement);

        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not load auction purchase history.",
                    exception
            );
        }
    }

    @Override
    public List<AuctionPurchaseRecord> findPendingByBuyer(
            UUID buyerId,
            int limit
    ) {
        Objects.requireNonNull(buyerId, "buyerId");
        validateLimit(limit);

        String sql = """
                SELECT *
                FROM ps_auction_purchase_history
                WHERE buyer_uuid = ?
                  AND status = 'PENDING'
                ORDER BY created_at ASC, request_id ASC
                LIMIT ?
                """;

        try (Connection connection = openConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setString(1, buyerId.toString());
            statement.setInt(2, limit);

            return readList(statement);

        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not load pending auction purchases.",
                    exception
            );
        }
    }

    @Override
    public List<AuctionPurchaseRecord> findSuccessfulByBuyer(
            UUID buyerId,
            int limit
    ) {
        Objects.requireNonNull(buyerId, "buyerId");
        validateLimit(limit);

        String sql = """
                SELECT *
                FROM ps_auction_purchase_history
                WHERE buyer_uuid = ?
                  AND status = 'SUCCESS'
                ORDER BY created_at DESC, request_id ASC
                LIMIT ?
                """;

        try (Connection connection = openConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setString(1, buyerId.toString());
            statement.setInt(2, limit);

            return readList(statement);

        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not load successful auction purchases.",
                    exception
            );
        }
    }

    private List<AuctionPurchaseRecord> readList(
            PreparedStatement statement
    ) throws SQLException {
        List<AuctionPurchaseRecord> records = new ArrayList<>();

        try (ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                records.add(readRecord(result));
            }
        }

        return List.copyOf(records);
    }

    private Connection openConnection() throws SQLException {
        Connection connection = connectionProvider.get();

        if (connection == null || connection.isClosed()) {
            throw new SQLException(
                    "Connection provider returned an invalid connection."
            );
        }

        return connection;
    }

    private static void validatePage(
            int limit,
            int offset
    ) {
        if (limit <= 0 || offset < 0) {
            throw new IllegalArgumentException(
                    "Invalid pagination."
            );
        }
    }

    private static void validateLimit(int limit) {
        if (limit < 1 || limit > 1000) {
            throw new IllegalArgumentException(
                    "Invalid query limit."
            );
        }
    }

    private static void bindRecord(
            PreparedStatement statement,
            AuctionPurchaseRecord record
    ) throws SQLException {
        statement.setString(1, record.requestId().toString());
        statement.setString(2, record.listingId().toString());
        statement.setString(3, record.buyerId().toString());
        statement.setString(4, record.sellerId().toString());
        statement.setString(5, record.itemType());
        statement.setInt(6, record.itemAmount());
        statement.setLong(7, record.price());
        statement.setString(8, record.status().name());
        statement.setLong(9, record.createdAt());
        statement.setLong(10, record.updatedAt());
        statement.setString(11, record.itemData());
        statement.setString(12, record.stage().name());
        statement.setInt(
                13,
                record.rollbackRequested() ? 1 : 0
        );
        statement.setString(14, record.rollbackStage().name());
        statement.setString(15, record.lastError());
    }

    private static AuctionPurchaseRecord readRecord(
            ResultSet result
    ) throws SQLException {
        return new AuctionPurchaseRecord(
                UUID.fromString(result.getString("request_id")),
                UUID.fromString(result.getString("listing_id")),
                UUID.fromString(result.getString("buyer_uuid")),
                UUID.fromString(result.getString("seller_uuid")),
                result.getString("item_type"),
                result.getInt("item_amount"),
                result.getLong("price"),
                result.getString("item_data"),
                AuctionPurchaseStatus.valueOf(
                        result.getString("status")
                ),
                AuctionPurchaseStage.valueOf(
                        result.getString("stage")
                ),
                result.getInt("rollback_requested") != 0,
                AuctionPurchaseRollbackStage.valueOf(
                        result.getString("rollback_stage")
                ),
                result.getString("last_error"),
                result.getLong("created_at"),
                result.getLong("updated_at")
        );
    }
                    }
