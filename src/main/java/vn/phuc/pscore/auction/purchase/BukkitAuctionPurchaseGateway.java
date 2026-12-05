
package vn.phuc.pscore.auction.purchase;

import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.auction.AuctionListing;
import vn.phuc.pscore.auction.AuctionListingRepository;
import vn.phuc.pscore.auction.AuctionListingStatus;
import vn.phuc.pscore.database.DatabaseManager;
import vn.phuc.pscore.economy.AccountRepository;
import vn.phuc.pscore.economy.EconomyTransaction;
import vn.phuc.pscore.economy.Money;
import vn.phuc.pscore.economy.SqliteAccountRepository;
import vn.phuc.pscore.economy.SqliteTransactionRepository;
import vn.phuc.pscore.economy.TransactionRepository;
import vn.phuc.pscore.economy.TransactionStatus;
import vn.phuc.pscore.economy.TransactionType;

import java.nio.charset.StandardCharsets;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public final class BukkitAuctionPurchaseGateway
        implements AuctionPurchaseGateway {

    private static final String RESERVATION_TABLE =
            "ps_auction_reservations";

    private final PSCore plugin;
    private final DatabaseManager database;
    private final AuctionListingRepository listings;
    private final AccountRepository accounts;
    private final TransactionRepository transactions;
    private final NamespacedKey deliveryKey;

    public BukkitAuctionPurchaseGateway(
            PSCore plugin,
            AuctionListingRepository listings
    ) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.database = plugin.getDatabaseManager();
        this.listings = Objects.requireNonNull(
                listings,
                "listings"
        );
        this.accounts = new SqliteAccountRepository();
        this.transactions = new SqliteTransactionRepository();
        this.deliveryKey = new NamespacedKey(
                plugin,
                "auction_purchase_delivery"
        );
    }

    public void initialize() {
        database.getTransactions().execute(connection -> {
            try (Statement statement =
                         connection.createStatement()) {

                statement.execute("""
                        CREATE TABLE IF NOT EXISTS ps_auction_reservations (
                            listing_id TEXT PRIMARY KEY,
                            buyer_uuid TEXT NOT NULL,
                            transaction_id TEXT NOT NULL UNIQUE,
                            reserved_at INTEGER NOT NULL
                        )
                        """);
            }

            return null;
        });
    }

    @Override
    public ListingSnapshot getListing(UUID listingId) {
        Objects.requireNonNull(listingId, "listingId");

        AuctionListing listing = listings.findById(listingId)
                .orElse(null);

        if (listing == null
                || listing.getStatus()
                != AuctionListingStatus.ACTIVE) {
            return null;
        }

        return new ListingSnapshot(
                listing.getListingId(),
                listing.getSellerUuid(),
                listing.getItemData().toItemStack(),
                listing.getPrice().getAmount()
        );
    }

    @Override
    public boolean reserveListing(
            UUID listingId,
            UUID buyerId,
            UUID transactionId
    ) {
        Objects.requireNonNull(listingId, "listingId");
        Objects.requireNonNull(buyerId, "buyerId");
        Objects.requireNonNull(transactionId, "transactionId");

        return database.getTransactions().execute(connection -> {
            String existingSql = """
                    SELECT buyer_uuid, transaction_id
                    FROM ps_auction_reservations
                    WHERE listing_id = ?
                    """;

            try (PreparedStatement existing =
                         connection.prepareStatement(existingSql)) {

                existing.setString(1, listingId.toString());

                try (ResultSet result = existing.executeQuery()) {
                    if (result.next()) {
                        return buyerId.toString().equals(
                                result.getString("buyer_uuid")
                        ) && transactionId.toString().equals(
                                result.getString("transaction_id")
                        );
                    }
                }
            }

            String listingSql = """
                    SELECT seller_uuid, status
                    FROM auction_listings
                    WHERE listing_id = ?
                    """;

            String sellerUuid;

            try (PreparedStatement select =
                         connection.prepareStatement(listingSql)) {

                select.setString(1, listingId.toString());

                try (ResultSet result = select.executeQuery()) {
                    if (!result.next()
                            || !AuctionListingStatus.ACTIVE.name().equals(
                                    result.getString("status")
                            )) {
                        return false;
                    }

                    sellerUuid = result.getString("seller_uuid");
                }
            }

            if (buyerId.toString().equals(sellerUuid)) {
                return false;
            }

            String escrowSql = """
                    SELECT 1
                    FROM item_escrow
                    WHERE transaction_id = ?
                      AND owner_uuid = ?
                      AND item_state = 'HELD'
                    LIMIT 1
                    """;

            try (PreparedStatement escrow =
                         connection.prepareStatement(escrowSql)) {

                escrow.setString(1, listingId.toString());
                escrow.setString(2, sellerUuid);

                try (ResultSet result = escrow.executeQuery()) {
                    if (!result.next()) {
                        return false;
                    }
                }
            }

            String updateListingSql = """
                    UPDATE auction_listings
                    SET status = 'RESERVED',
                        updated_at = ?
                    WHERE listing_id = ?
                      AND status = 'ACTIVE'
                    """;

            long now = System.currentTimeMillis();

            try (PreparedStatement update =
                         connection.prepareStatement(
                                 updateListingSql
                         )) {

                update.setLong(1, now);
                update.setString(2, listingId.toString());

                if (update.executeUpdate() != 1) {
                    return false;
                }
            }

            String insertReservationSql = """
                    INSERT INTO ps_auction_reservations (
                        listing_id,
                        buyer_uuid,
                        transaction_id,
                        reserved_at
                    ) VALUES (?, ?, ?, ?)
                    """;

            try (PreparedStatement insert =
                         connection.prepareStatement(
                                 insertReservationSql
                         )) {

                insert.setString(1, listingId.toString());
                insert.setString(2, buyerId.toString());
                insert.setString(3, transactionId.toString());
                insert.setLong(4, now);
                insert.executeUpdate();
            }

            return true;
        });
    }

    @Override
    public boolean releaseListing(
            UUID listingId,
            UUID transactionId
    ) {
        Objects.requireNonNull(listingId, "listingId");
        Objects.requireNonNull(transactionId, "transactionId");

        return database.getTransactions().execute(connection -> {
            String statusSql = """
                    SELECT status
                    FROM auction_listings
                    WHERE listing_id = ?
                    """;

            String status;

            try (PreparedStatement select =
                         connection.prepareStatement(statusSql)) {

                select.setString(1, listingId.toString());

                try (ResultSet result = select.executeQuery()) {
                    if (!result.next()) {
                        return false;
                    }

                    status = result.getString("status");
                }
            }

            if (AuctionListingStatus.ACTIVE.name().equals(status)) {
                return true;
            }

            if (!AuctionListingStatus.RESERVED.name().equals(status)) {
                return false;
            }

            String reservationSql = """
                    SELECT transaction_id
                    FROM ps_auction_reservations
                    WHERE listing_id = ?
                    """;

            try (PreparedStatement reservation =
                         connection.prepareStatement(reservationSql)) {

                reservation.setString(1, listingId.toString());

                try (ResultSet result = reservation.executeQuery()) {
                    if (!result.next()
                            || !transactionId.toString().equals(
                                    result.getString("transaction_id")
                            )) {
                        return false;
                    }
                }
            }

            String updateSql = """
                    UPDATE auction_listings
                    SET status = 'ACTIVE',
                        updated_at = ?
                    WHERE listing_id = ?
                      AND status = 'RESERVED'
                    """;

            try (PreparedStatement update =
                         connection.prepareStatement(updateSql)) {

                update.setLong(
                        1,
                        System.currentTimeMillis()
                );
                update.setString(2, listingId.toString());

                if (update.executeUpdate() != 1) {
                    return false;
                }
            }

            String deleteSql = """
                    DELETE FROM ps_auction_reservations
                    WHERE listing_id = ?
                      AND transaction_id = ?
                    """;

            try (PreparedStatement delete =
                         connection.prepareStatement(deleteSql)) {

                delete.setString(1, listingId.toString());
                delete.setString(2, transactionId.toString());

                return delete.executeUpdate() == 1;
            }
        });
    }

    @Override
    public boolean debitBuyer(
            UUID buyerId,
            long amount,
            UUID transactionId
    ) {
        return applyMoneyOperation(
                buyerId,
                null,
                amount,
                transactionId,
                "buyer-debit",
                TransactionType.AUCTION_PURCHASE,
                "Thanh toán mua vật phẩm AH",
                true
        );
    }

    @Override
    public boolean refundBuyer(
            UUID buyerId,
            long amount,
            UUID transactionId
    ) {
        return applyMoneyOperation(
                null,
                buyerId,
                amount,
                transactionId,
                "buyer-refund",
                TransactionType.AUCTION_PURCHASE,
                "Hoàn tiền giao dịch AH",
                false
        );
    }

    @Override
    public boolean creditSeller(
            UUID sellerId,
            long amount,
            UUID transactionId
    ) {
        return applyMoneyOperation(
                null,
                sellerId,
                amount,
                transactionId,
                "seller-credit",
                TransactionType.AUCTION_SALE,
                "Nhận tiền bán vật phẩm AH",
                false
        );
    }

    @Override
    public boolean withdrawSeller(
            UUID sellerId,
            long amount,
            UUID transactionId
    ) {
        return applyMoneyOperation(
                sellerId,
                null,
                amount,
                transactionId,
                "seller-reversal",
                TransactionType.AUCTION_SALE,
                "Thu hồi khoản thanh toán AH",
                true
        );
    }

    private boolean applyMoneyOperation(
            UUID debitPlayer,
            UUID creditPlayer,
            long amount,
            UUID requestId,
            String operation,
            TransactionType type,
            String description,
            boolean debit
    ) {
        Objects.requireNonNull(requestId, "requestId");

        if (amount <= 0 || (debitPlayer == null && creditPlayer == null)) {
            return false;
        }

        UUID economyTransactionId = UUID.nameUUIDFromBytes(
                (requestId + ":" + operation)
                        .getBytes(StandardCharsets.UTF_8)
        );

        Money money = Money.of(amount);

        return database.getTransactions().execute(connection -> {
            Optional<EconomyTransaction> existing =
                    transactions.find(
                            connection,
                            economyTransactionId
                    );

            if (existing.isPresent()) {
                EconomyTransaction previous = existing.get();

                return previous.getStatus()
                        == TransactionStatus.COMPLETED
                        && previous.getType() == type
                        && previous.getAmount().equals(money)
                        && Objects.equals(
                                previous.getSourcePlayer(),
                                debitPlayer
                        )
                        && Objects.equals(
                                previous.getTargetPlayer(),
                                creditPlayer
                        );
            }

            long now = Instant.now().getEpochSecond();

            if (debitPlayer != null) {
                accounts.createIfAbsent(
                        connection,
                        debitPlayer,
                        resolvePlayerName(debitPlayer),
                        now
                );
            }

            if (creditPlayer != null) {
                accounts.createIfAbsent(
                        connection,
                        creditPlayer,
                        resolvePlayerName(creditPlayer),
                        now
                );
            }

            if (debit) {
                if (debitPlayer == null
                        || !accounts.debit(
                                connection,
                                debitPlayer,
                                money,
                                now
                        )) {
                    return false;
                }
            } else {
                if (creditPlayer == null) {
                    return false;
                }

                accounts.credit(
                        connection,
                        creditPlayer,
                        money,
                        now
                );
            }

            EconomyTransaction journal = new EconomyTransaction(
                    economyTransactionId,
                    debitPlayer,
                    creditPlayer,
                    money,
                    type,
                    TransactionStatus.PENDING,
                    description,
                    Instant.ofEpochSecond(now)
            );

            transactions.insert(connection, journal);

            transactions.updateStatus(
                    connection,
                    economyTransactionId,
                    TransactionStatus.COMPLETED,
                    now
            );

            return true;
        });
    }

    @Override
    public boolean deliverItem(
            UUID buyerId,
            ItemStack item,
            UUID transactionId
    ) {
        Objects.requireNonNull(buyerId, "buyerId");
        Objects.requireNonNull(item, "item");
        Objects.requireNonNull(transactionId, "transactionId");

        Player player = Bukkit.getPlayer(buyerId);

        if (player == null || !player.isOnline()
                || item.getType().isAir()
                || item.getAmount() <= 0) {
            return false;
        }

        if (hasDeliveryToken(player, transactionId)) {
            return true;
        }

        ItemStack tagged = addDeliveryToken(
                item,
                transactionId
        );

        PlayerInventory inventory = player.getInventory();

        if (!canFit(inventory, tagged)) {
            return false;
        }

        Map<Integer, ItemStack> leftovers =
                inventory.addItem(tagged);

        if (!leftovers.isEmpty()) {
            removeDeliveryToken(player, transactionId);
            return false;
        }

        return hasDeliveryToken(player, transactionId);
    }

    @Override
    public boolean reclaimDeliveredItem(
            UUID buyerId,
            ItemStack item,
            UUID transactionId
    ) {
        Objects.requireNonNull(buyerId, "buyerId");
        Objects.requireNonNull(item, "item");
        Objects.requireNonNull(transactionId, "transactionId");

        Player player = Bukkit.getPlayer(buyerId);

        if (player == null || !player.isOnline()) {
            return false;
        }

        PlayerInventory inventory = player.getInventory();
        ItemStack[] contents = inventory.getStorageContents();

        int foundAmount = 0;

        for (ItemStack content : contents) {
            if (content != null
                    && hasDeliveryToken(content, transactionId)) {
                foundAmount += content.getAmount();
            }
        }

        if (foundAmount != item.getAmount()) {
            return false;
        }

        boolean removed = false;

        for (int slot = 0; slot < contents.length; slot++) {
            ItemStack content = contents[slot];

            if (content != null
                    && hasDeliveryToken(content, transactionId)) {
                inventory.setItem(slot, null);
                removed = true;
            }
        }

        return removed;
    }

    @Override
    public boolean markListingSold(
            UUID listingId,
            UUID transactionId
    ) {
        Objects.requireNonNull(listingId, "listingId");
        Objects.requireNonNull(transactionId, "transactionId");

        UUID buyerId = database.getTransactions().execute(connection -> {
            String listingSql = """
                    SELECT seller_uuid, status
                    FROM auction_listings
                    WHERE listing_id = ?
                    """;

            String sellerUuid;
            String status;

            try (PreparedStatement select =
                         connection.prepareStatement(listingSql)) {

                select.setString(1, listingId.toString());

                try (ResultSet result = select.executeQuery()) {
                    if (!result.next()) {
                        return null;
                    }

                    sellerUuid = result.getString("seller_uuid");
                    status = result.getString("status");
                }
            }

            if (AuctionListingStatus.SOLD.name().equals(status)) {
                return null;
            }

            if (!AuctionListingStatus.RESERVED.name().equals(status)) {
                return null;
            }

            String reservationSql = """
                    SELECT buyer_uuid, transaction_id
                    FROM ps_auction_reservations
                    WHERE listing_id = ?
                    """;

            String reservedBuyer;

            try (PreparedStatement reservation =
                         connection.prepareStatement(reservationSql)) {

                reservation.setString(1, listingId.toString());

                try (ResultSet result = reservation.executeQuery()) {
                    if (!result.next()
                            || !transactionId.toString().equals(
                                    result.getString("transaction_id")
                            )) {
                        return null;
                    }

                    reservedBuyer = result.getString("buyer_uuid");
                }
            }

            long now = System.currentTimeMillis();

            String updateListingSql = """
                    UPDATE auction_listings
                    SET status = 'SOLD',
                        updated_at = ?
                    WHERE listing_id = ?
                      AND status = 'RESERVED'
                    """;

            try (PreparedStatement update =
                         connection.prepareStatement(updateListingSql)) {

                update.setLong(1, now);
                update.setString(2, listingId.toString());

                if (update.executeUpdate() != 1) {
                    throw new IllegalStateException(
                            "Could not finalize the auction listing."
                    );
                }
            }

            String consumeEscrowSql = """
                    UPDATE item_escrow
                    SET item_state = 'CONSUMED',
                        updated_at = ?
                    WHERE transaction_id = ?
                      AND owner_uuid = ?
                      AND item_state = 'HELD'
                    """;

            try (PreparedStatement consume =
                         connection.prepareStatement(consumeEscrowSql)) {

                consume.setLong(1, now);
                consume.setString(2, listingId.toString());
                consume.setString(3, sellerUuid);

                if (consume.executeUpdate() != 1) {
                    throw new IllegalStateException(
                            "Could not consume the auction escrow item."
                    );
                }
            }

            String deleteReservationSql = """
                    DELETE FROM ps_auction_reservations
                    WHERE listing_id = ?
                      AND transaction_id = ?
                    """;

            try (PreparedStatement delete =
                         connection.prepareStatement(
                                 deleteReservationSql
                         )) {

                delete.setString(1, listingId.toString());
                delete.setString(2, transactionId.toString());

                if (delete.executeUpdate() != 1) {
                    throw new IllegalStateException(
                            "Could not clear the auction reservation."
                    );
                }
            }

            return UUID.fromString(reservedBuyer);
        });

        if (buyerId != null) {
            Player buyer = Bukkit.getPlayer(buyerId);

            if (buyer != null && buyer.isOnline()) {
                removeDeliveryToken(buyer, transactionId);
            }
        }

        return buyerId != null;
    }

    private String resolvePlayerName(UUID playerId) {
        OfflinePlayer offlinePlayer =
                Bukkit.getOfflinePlayer(playerId);

        String name = offlinePlayer.getName();

        if (name == null || name.isBlank()) {
            return "Player-" + playerId.toString().substring(0, 8);
        }

        return name;
    }

    private ItemStack addDeliveryToken(
            ItemStack source,
            UUID transactionId
    ) {
        ItemStack tagged = source.clone();
        ItemMeta meta = tagged.getItemMeta();

        if (meta == null) {
            throw new IllegalStateException(
                    "Could not create item metadata for delivery."
            );
        }

        meta.getPersistentDataContainer().set(
                deliveryKey,
                PersistentDataType.STRING,
                transactionId.toString()
        );

        tagged.setItemMeta(meta);
        return tagged;
    }

    private boolean canFit(
            PlayerInventory inventory,
            ItemStack incoming
    ) {
        ItemStack[] simulated = inventory.getStorageContents();

        int remaining = incoming.getAmount();
        int maxStackSize = Math.min(
                incoming.getMaxStackSize(),
                inventory.getMaxStackSize()
        );

        for (ItemStack existing : simulated) {
            if (existing == null || existing.getType().isAir()) {
                continue;
            }

            if (!existing.isSimilar(incoming)) {
                continue;
            }

            int slotLimit = Math.min(
                    existing.getMaxStackSize(),
                    maxStackSize
            );

            int available = Math.max(
                    0,
                    slotLimit - existing.getAmount()
            );

            int moved = Math.min(remaining, available);

            existing.setAmount(existing.getAmount() + moved);
            remaining -= moved;

            if (remaining <= 0) {
                return true;
            }
        }

        for (int slot = 0; slot < simulated.length; slot++) {
            ItemStack existing = simulated[slot];

            if (existing != null && !existing.getType().isAir()) {
                continue;
            }

            int moved = Math.min(
                    remaining,
                    maxStackSize
            );

            simulated[slot] = incoming.clone();
            simulated[slot].setAmount(moved);
            remaining -= moved;

            if (remaining <= 0) {
                return true;
            }
        }

        return remaining <= 0;
    }

    private boolean hasDeliveryToken(
            Player player,
            UUID transactionId
    ) {
        for (ItemStack item : player.getInventory().getStorageContents()) {
            if (item != null
                    && hasDeliveryToken(item, transactionId)) {
                return true;
            }
        }

        return false;
    }

    private boolean hasDeliveryToken(
            ItemStack item,
            UUID transactionId
    ) {
        if (item == null || !item.hasItemMeta()) {
            return false;
        }

        String stored = item.getItemMeta()
                .getPersistentDataContainer()
                .get(
                        deliveryKey,
                        PersistentDataType.STRING
                );

        return transactionId.toString().equals(stored);
    }

    private void removeDeliveryToken(
            Player player,
            UUID transactionId
    ) {
        PlayerInventory inventory = player.getInventory();
        ItemStack[] contents = inventory.getStorageContents();

        for (int slot = 0; slot < contents.length; slot++) {
            ItemStack item = contents[slot];

            if (!hasDeliveryToken(item, transactionId)) {
                continue;
            }

            ItemStack cleaned = item.clone();
            ItemMeta meta = cleaned.getItemMeta();

            if (meta == null) {
                continue;
            }

            meta.getPersistentDataContainer().remove(deliveryKey);
            cleaned.setItemMeta(meta);
            inventory.setItem(slot, cleaned);
        }
    }
}
