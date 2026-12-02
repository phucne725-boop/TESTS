
package vn.phuc.pscore.auction.escrow;

import vn.phuc.pscore.auction.AuctionListing;
import vn.phuc.pscore.auction.AuctionListingStatus;
import vn.phuc.pscore.database.DatabaseManager;

import java.sql.PreparedStatement;
import java.util.Arrays;
import java.util.Objects;

public final class AuctionListingEscrowStore {

    private final DatabaseManager database;

    public AuctionListingEscrowStore(DatabaseManager database) {
        this.database = Objects.requireNonNull(database);
    }

    /**
     * Lưu tin đăng bán và dữ liệu Escrow trong cùng một transaction.
     *
     * Phương thức này không chỉnh sửa inventory của người chơi.
     * Việc trừ vật phẩm chỉ được thực hiện sau khi phương thức
     * hoàn tất thành công và phải chạy trên Bukkit main thread.
     */
    public void create(
            AuctionListing listing,
            AuctionEscrowRecord escrow
    ) {
        Objects.requireNonNull(listing, "listing");
        Objects.requireNonNull(escrow, "escrow");

        validate(listing, escrow);

        database.getTransactions().execute(connection -> {
            insertJournal(connection, escrow);
            insertEscrow(connection, escrow);
            insertListing(connection, listing);
            return null;
        });
    }

    private void validate(
            AuctionListing listing,
            AuctionEscrowRecord escrow
    ) {
        if (!listing.getSellerUuid().equals(escrow.getOwnerUuid())) {
            throw new IllegalArgumentException(
                    "Listing seller and escrow owner do not match."
            );
        }

        if (listing.getStatus() != AuctionListingStatus.ACTIVE) {
            throw new IllegalArgumentException(
                    "A new auction listing must be ACTIVE."
            );
        }

        if (escrow.getState() != AuctionEscrowState.HELD) {
            throw new IllegalArgumentException(
                    "A new listing escrow must be HELD."
            );
        }

        if (!Arrays.equals(
                listing.getItemData().getSerializedItem(),
                escrow.getItemData()
        )) {
            throw new IllegalArgumentException(
                    "Listing item data and escrow item data do not match."
            );
        }
    }

    private void insertJournal(
            java.sql.Connection connection,
            AuctionEscrowRecord escrow
    ) throws Exception {
        String sql = """
                INSERT INTO transaction_journal (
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

        try (PreparedStatement statement =
                     connection.prepareStatement(sql)) {
            statement.setString(
                    1,
                    escrow.getTransactionId().toString()
            );
            statement.setString(2, "AUCTION_ESCROW");
            statement.setString(3, "COMMITTED");
            statement.setString(
                    4,
                    escrow.getOwnerUuid().toString()
            );
            statement.setString(5, null);
            statement.setLong(6, 0L);
            statement.setString(
                    7,
                    escrow.getEscrowId().toString()
            );
            statement.setLong(8, escrow.getCreatedAt());
            statement.setLong(9, escrow.getUpdatedAt());

            statement.executeUpdate();
        }
    }

    private void insertEscrow(
            java.sql.Connection connection,
            AuctionEscrowRecord escrow
    ) throws Exception {
        String sql = """
                INSERT INTO item_escrow (
                    escrow_id,
                    transaction_id,
                    owner_uuid,
                    item_data,
                    item_state,
                    created_at,
                    updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?)
                """;

        try (PreparedStatement statement =
                     connection.prepareStatement(sql)) {
            statement.setString(
                    1,
                    escrow.getEscrowId().toString()
            );
            statement.setString(
                    2,
                    escrow.getTransactionId().toString()
            );
            statement.setString(
                    3,
                    escrow.getOwnerUuid().toString()
            );
            statement.setBytes(4, escrow.getItemData());
            statement.setString(5, escrow.getState().name());
            statement.setLong(6, escrow.getCreatedAt());
            statement.setLong(7, escrow.getUpdatedAt());

            statement.executeUpdate();
        }
    }

    private void insertListing(
            java.sql.Connection connection,
            AuctionListing listing
    ) throws Exception {
        String sql = """
                INSERT INTO auction_listings (
                    listing_id,
                    seller_uuid,
                    item_data,
                    quantity,
                    price,
                    status,
                    created_at,
                    updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """;

        try (PreparedStatement statement =
                     connection.prepareStatement(sql)) {
            statement.setString(
                    1,
                    listing.getListingId().toString()
            );
            statement.setString(
                    2,
                    listing.getSellerUuid().toString()
            );
            statement.setBytes(
                    3,
                    listing.getItemData().getSerializedItem()
            );
            statement.setInt(4, listing.getQuantity());
            statement.setLong(
                    5,
                    listing.getPrice().getAmount()
            );
            statement.setString(
                    6,
                    listing.getStatus().name()
            );
            statement.setLong(7, listing.getCreatedAt());
            statement.setLong(8, listing.getUpdatedAt());

            statement.executeUpdate();
        }
    }
}
