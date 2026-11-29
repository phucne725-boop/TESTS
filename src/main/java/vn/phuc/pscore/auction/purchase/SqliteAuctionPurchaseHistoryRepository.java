package vn.phuc.pscore.auction.purchase;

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

    /*
     * Provider phải trả về Connection mới cho mỗi lần gọi.
     * Repository sẽ đóng Connection sau khi sử dụng.
     */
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
        String createTable = """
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
                    updated_at INTEGER NOT NULL
                )
                """;

        try (Connection connection = openConnection();
             Statement statement = connection.createStatement()) {

            statement.execute(createTable);

            statement.execute("""
                    CREATE INDEX IF NOT EXISTS
                    idx_ps_auction_history_buyer
                    ON ps_auction_purchase_history(buyer_uuid)
                    """);

            statement.execute("""
                    CREATE INDEX IF NOT EXISTS
                    idx_ps_auction_history_seller
                    ON ps_auction_purchase_history(seller_uuid)
                    """);

        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not initialize auction purchase history",
                    exception
            );
        }
    }

    @Override
    public boolean insertIfAbsent(AuctionPurchaseRecord record) {
        Objects.requireNonNull(record, "record");

        String sql = """
                INSERT OR IGNORE INTO ps_auction_purchase_history
                (request_id, listing_id, buyer_uuid, seller_uuid,
                 item_type, item_amount, price, status, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;

        try (Connection connection = openConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            bindRecord(statement, record);
            return statement.executeUpdate() == 1;

        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not insert auction purchase history",
                    exception
            );
        }
    }

    @Override
    public boolean update(AuctionPurchaseRecord record) {
        Objects.requireNonNull(record, "record");

        String sql = """
                UPDATE ps_auction_purchase_history
                SET status = ?, updated_at = ?
                WHERE request_id = ?
                """;

        try (Connection connection = openConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setString(1, record.status().name());
            statement.setLong(2, record.updatedAt());
            statement.setString(3, record.requestId().toString());

            return statement.executeUpdate() == 1;

        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not update auction purchase history",
                    exception
            );
        }
    }

    @Override
    public Optional<AuctionPurchaseRecord> findByRequestId(
            UUID requestId
    ) {
        Objects.requireNonNull(requestId, "requestId");

        String sql = """
                SELECT * FROM ps_auction_purchase_history
                WHERE request_id = ?
                """;

        try (Connection connection = openConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setString(1, requestId.toString());

            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    return Optional.empty();
                }

                return Optional.of(readRecord(result));
            }

        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not read auction purchase history",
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

        if (limit <= 0 || offset < 0) {
            throw new IllegalArgumentException(
                    "Invalid pagination"
            );
        }

        String sql = """
                SELECT * FROM ps_auction_purchase_history
                WHERE buyer_uuid = ? OR seller_uuid = ?
                ORDER BY created_at DESC, request_id ASC
                LIMIT ? OFFSET ?
                """;

        List<AuctionPurchaseRecord> records = new ArrayList<>();

        try (Connection connection = openConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setString(1, playerId.toString());
            statement.setString(2, playerId.toString());
            statement.setInt(3, limit);
            statement.setInt(4, offset);

            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    records.add(readRecord(result));
                }
            }

            return List.copyOf(records);

        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not load auction purchase history",
                    exception
            );
        }
    }

    private Connection openConnection() throws SQLException {
        Connection connection = connectionProvider.get();

        if (connection == null || connection.isClosed()) {
            throw new SQLException(
                    "Connection provider returned an invalid connection"
            );
        }

        return connection;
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
                AuctionPurchaseStatus.valueOf(
                        result.getString("status")
                ),
                result.getLong("created_at"),
                result.getLong("updated_at")
        );
    }
          }
