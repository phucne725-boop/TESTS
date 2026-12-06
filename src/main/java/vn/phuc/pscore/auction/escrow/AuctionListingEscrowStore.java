package vn.phuc.pscore.auction.escrow;

import vn.phuc.pscore.auction.AuctionListing;
import vn.phuc.pscore.auction.AuctionListingStatus;
import vn.phuc.pscore.database.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Objects;
import java.util.UUID;

/**
 * Saves auction listing and escrow data in one SQLite transaction.
 */
public final class AuctionListingEscrowStore {

    private final DatabaseManager database;

    public AuctionListingEscrowStore(DatabaseManager database) {
        this.database = Objects.requireNonNull(
                database,
                "database"
        );
    }

    /**
     * Creates a listing and holds its item in escrow.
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

    /**
     * Cancels an active listing and moves its escrow to CLAIMABLE.
     */
    public boolean cancelToClaimable(
            UUID listingId,
            UUID ownerUuid,
            long now
    ) {
        return closeToClaimable(
                listingId,
                ownerUuid,
                now,
                AuctionListingStatus.CANCELLED
        );
    }

    /**
     * Expires an active listing and moves its escrow to CLAIMABLE.
     */
    public boolean expireToClaimable(
            UUID listingId,
            UUID ownerUuid,
            long now
    ) {
        return closeToClaimable(
                listingId,
                ownerUuid,
                now,
                AuctionListingStatus.EXPIRED
        );
    }

    /**
     * Closes a listing and moves its escrow in the same transaction.
     *
     * Legacy listings without an escrow row are migrated into a claimable
     * escrow record before the transaction is committed.
     */
    private boolean closeToClaimable(
            UUID listingId,
            UUID ownerUuid,
            long now,
            AuctionListingStatus closedStatus
    ) {
        Objects.requireNonNull(listingId, "listingId");
        Objects.requireNonNull(ownerUuid, "ownerUuid");
        Objects.requireNonNull(closedStatus, "closedStatus");

        if (closedStatus != AuctionListingStatus.CANCELLED
                && closedStatus != AuctionListingStatus.EXPIRED) {
            throw new IllegalArgumentException(
                    "Only cancelled or expired listings can be claimed."
            );
        }

        if (now < 0) {
            throw new IllegalArgumentException(
                    "Invalid listing close timestamp."
            );
        }

        return database.getTransactions().execute(connection -> {
            String closeSql = """
                    UPDATE auction_listings
                    SET status = ?,
                        updated_at = ?
                    WHERE listing_id = ?
                      AND seller_uuid = ?
                      AND status = ?
                    """;

            try (PreparedStatement statement =
                         connection.prepareStatement(closeSql)) {

                statement.setString(1, closedStatus.name());
                statement.setLong(2, now);
                statement.setString(3, listingId.toString());
                statement.setString(4, ownerUuid.toString());
                statement.setString(
                        5,
                        AuctionListingStatus.ACTIVE.name()
                );

                if (statement.executeUpdate() != 1) {
                    return false;
                }
            }

            String escrowSql = """
                    UPDATE item_escrow
                    SET item_state = ?,
                        updated_at = ?
                    WHERE transaction_id = ?
                      AND owner_uuid = ?
                      AND item_state = ?
                    """;

            int moved;

            try (PreparedStatement statement =
                         connection.prepareStatement(escrowSql)) {

                statement.setString(
                        1,
                        AuctionEscrowState.CLAIMABLE.name()
                );
                statement.setLong(2, now);
                statement.setString(3, listingId.toString());
                statement.setString(4, ownerUuid.toString());
                statement.setString(
                        5,
                        AuctionEscrowState.HELD.name()
                );

                moved = statement.executeUpdate();
            }

            if (moved == 0) {
                createLegacyClaim(
                        connection,
                        listingId,
                        ownerUuid,
                        now
                );
            }

            return true;
        });
    }

    /**
     * Creates a claimable escrow record for an older listing.
     */
    private void createLegacyClaim(
            Connection connection,
            UUID listingId,
            UUID ownerUuid,
            long now
    ) throws SQLException {

        String loadSql = """
                SELECT item_data, created_at
                FROM auction_listings
                WHERE listing_id = ?
                  AND seller_uuid = ?
                """;

        byte[] itemData;
        long createdAt;

        try (PreparedStatement select =
                     connection.prepareStatement(loadSql)) {

            select.setString(1, listingId.toString());
            select.setString(2, ownerUuid.toString());

            try (ResultSet result = select.executeQuery()) {
                if (!result.next()) {
                    throw new SQLException(
                            "Closed listing payload is missing."
                    );
                }

                itemData = result.getBytes("item_data");
                createdAt = result.getLong("created_at");
            }
        }

        if (itemData == null || itemData.length == 0) {
            throw new SQLException(
                    "Closed listing has invalid item data."
            );
        }

        String stateSql = """
                SELECT item_state
                FROM item_escrow
                WHERE transaction_id = ?
                  AND owner_uuid = ?
                """;

        try (PreparedStatement stateQuery =
                     connection.prepareStatement(stateSql)) {

            stateQuery.setString(1, listingId.toString());
            stateQuery.setString(2, ownerUuid.toString());

            try (ResultSet result = stateQuery.executeQuery()) {
                if (result.next()) {
                    throw new SQLException(
                            "Listing escrow exists in an unexpected state: "
                                    + result.getString("item_state")
                    );
                }
            }
        }

        UUID escrowId = UUID.randomUUID();

        String journalSql = """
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

        try (PreparedStatement journal =
                     connection.prepareStatement(journalSql)) {

            journal.setString(1, listingId.toString());
            journal.setString(2, "AUCTION_ESCROW");
            journal.setString(3, "COMMITTED");
            journal.setString(4, ownerUuid.toString());
            journal.setString(5, null);
            journal.setLong(6, 0L);
            journal.setString(7, escrowId.toString());
            journal.setLong(8, createdAt);
            journal.setLong(9, now);

            journal.executeUpdate();
        }

        String insertSql = """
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

        try (PreparedStatement insert =
                     connection.prepareStatement(insertSql)) {

            insert.setString(1, escrowId.toString());
            insert.setString(2, listingId.toString());
            insert.setString(3, ownerUuid.toString());
            insert.setBytes(4, itemData);
            insert.setString(
                    5,
                    AuctionEscrowState.CLAIMABLE.name()
            );
            insert.setLong(6, createdAt);
            insert.setLong(7, now);

            insert.executeUpdate();
        }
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

        if (!listing.getListingId().equals(escrow.getTransactionId())) {
            throw new IllegalArgumentException(
                    "Escrow transaction ID must equal listing ID."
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
            Connection connection,
            AuctionEscrowRecord escrow
    ) throws SQLException {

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
            Connection connection,
            AuctionEscrowRecord escrow
    ) throws SQLException {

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
            Connection connection,
            AuctionListing listing
    ) throws SQLException {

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
