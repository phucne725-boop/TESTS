
package vn.phuc.pscore.auction;

import vn.phuc.pscore.database.DatabaseManager;
import vn.phuc.pscore.economy.Money;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public final class SqliteAuctionListingRepository
        implements AuctionListingRepository {

    private final DatabaseManager database;

    public SqliteAuctionListingRepository(DatabaseManager database) {
        this.database = Objects.requireNonNull(
                database,
                "database"
        );
    }

    @Override
    public void save(AuctionListing listing) {
        Objects.requireNonNull(listing, "listing");

        if (listing.getStatus() != AuctionListingStatus.ACTIVE) {
            throw new IllegalArgumentException(
                    "New auction listings must start as ACTIVE."
            );
        }

        database.getTransactions().execute(connection -> {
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
                statement.setInt(
                        4,
                        listing.getQuantity()
                );
                statement.setLong(
                        5,
                        listing.getPrice().getAmount()
                );
                statement.setString(
                        6,
                        listing.getStatus().name()
                );
                statement.setLong(
                        7,
                        listing.getCreatedAt()
                );
                statement.setLong(
                        8,
                        listing.getUpdatedAt()
                );

                statement.executeUpdate();
            }

            return null;
        });
    }

    @Override
    public Optional<AuctionListing> findById(UUID listingId) {
        Objects.requireNonNull(listingId, "listingId");

        String sql = """
                SELECT *
                FROM auction_listings
                WHERE listing_id = ?
                """;

        try (Connection connection = database.getConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setString(
                    1,
                    listingId.toString()
            );

            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    return Optional.empty();
                }

                return Optional.of(mapListing(result));
            }

        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not load auction listing.",
                    exception
            );
        }
    }

    @Override
    public List<AuctionListing> findActiveListings() {
        String sql = """
                SELECT *
                FROM auction_listings
                WHERE status = ?
                ORDER BY created_at DESC, listing_id ASC
                """;

        return queryListings(
                sql,
                AuctionListingStatus.ACTIVE.name()
        );
    }

    @Override
    public List<AuctionListing> findActiveListingsBySeller(
            UUID sellerUuid
    ) {
        Objects.requireNonNull(sellerUuid, "sellerUuid");

        String sql = """
                SELECT *
                FROM auction_listings
                WHERE seller_uuid = ?
                  AND status = ?
                ORDER BY created_at DESC, listing_id ASC
                """;

        return queryListings(
                sql,
                sellerUuid.toString(),
                AuctionListingStatus.ACTIVE.name()
        );
    }

    @Override
    public int countActiveBySeller(UUID sellerUuid) {
        Objects.requireNonNull(sellerUuid, "sellerUuid");

        String sql = """
                SELECT COUNT(*)
                FROM auction_listings
                WHERE seller_uuid = ?
                  AND status = ?
                """;

        try (Connection connection = database.getConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setString(
                    1,
                    sellerUuid.toString()
            );
            statement.setString(
                    2,
                    AuctionListingStatus.ACTIVE.name()
            );

            try (ResultSet result = statement.executeQuery()) {
                return result.next()
                        ? result.getInt(1)
                        : 0;
            }

        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not count seller auction listings.",
                    exception
            );
        }
    }

    @Override
    public boolean updateStatus(
            UUID listingId,
            AuctionListingStatus expectedStatus,
            AuctionListingStatus newStatus,
            long updatedAt
    ) {
        Objects.requireNonNull(listingId, "listingId");
        Objects.requireNonNull(expectedStatus, "expectedStatus");
        Objects.requireNonNull(newStatus, "newStatus");

        if (updatedAt < 0 || !isAllowedTransition(
                expectedStatus,
                newStatus
        )) {
            return false;
        }

        String sql = """
                UPDATE auction_listings
                SET status = ?,
                    updated_at = ?
                WHERE listing_id = ?
                  AND status = ?
                """;

        return database.getTransactions().execute(connection -> {
            try (PreparedStatement statement =
                         connection.prepareStatement(sql)) {

                statement.setString(1, newStatus.name());
                statement.setLong(2, updatedAt);
                statement.setString(3, listingId.toString());
                statement.setString(4, expectedStatus.name());

                return statement.executeUpdate() == 1;
            }
        });
    }

    private boolean isAllowedTransition(
            AuctionListingStatus from,
            AuctionListingStatus to
    ) {
        return switch (from) {
            case ACTIVE ->
                    to == AuctionListingStatus.RESERVED
                            || to == AuctionListingStatus.SOLD
                            || to == AuctionListingStatus.CANCELLED
                            || to == AuctionListingStatus.EXPIRED;

            case RESERVED ->
                    to == AuctionListingStatus.ACTIVE
                            || to == AuctionListingStatus.SOLD;

            case SOLD, CANCELLED, EXPIRED -> false;
        };
    }

    private List<AuctionListing> queryListings(
            String sql,
            String... parameters
    ) {
        List<AuctionListing> listings = new ArrayList<>();

        try (Connection connection = database.getConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            for (int index = 0;
                 index < parameters.length;
                 index++) {
                statement.setString(
                        index + 1,
                        parameters[index]
                );
            }

            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    listings.add(mapListing(result));
                }
            }

            return List.copyOf(listings);

        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not load auction listings.",
                    exception
            );
        }
    }

    private AuctionListing mapListing(ResultSet result)
            throws SQLException {

        UUID listingId = UUID.fromString(
                result.getString("listing_id")
        );

        UUID sellerUuid = UUID.fromString(
                result.getString("seller_uuid")
        );

        int quantity = result.getInt("quantity");

        AuctionItemData itemData = AuctionItemData.fromSerialized(
                result.getBytes("item_data"),
                quantity
        );

        return new AuctionListing(
                listingId,
                sellerUuid,
                itemData,
                quantity,
                Money.of(result.getLong("price")),
                AuctionListingStatus.valueOf(
                        result.getString("status")
                ),
                result.getLong("created_at"),
                result.getLong("updated_at")
        );
    }
}
