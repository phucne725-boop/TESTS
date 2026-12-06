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
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Bukkit/SQLite implementation of the idempotent purchase gateway.
 */
public final class BukkitAuctionPurchaseGateway
        implements AuctionPurchaseGateway {

    private final DatabaseManager database;
    private final AuctionListingRepository listings;
    private final AccountRepository accounts;
    private final TransactionRepository transactions;

    private final NamespacedKey deliveryKey;
    private final NamespacedKey legacyDeliveryAmountKey;

    public BukkitAuctionPurchaseGateway(
            PSCore plugin,
            AuctionListingRepository listings
    ) {
        Objects.requireNonNull(plugin, "plugin");

        this.database = plugin.getDatabaseManager();
        this.listings = Objects.requireNonNull(listings, "listings");
        this.accounts = new SqliteAccountRepository();
        this.transactions = new SqliteTransactionRepository();

        this.deliveryKey = new NamespacedKey(
                plugin,
                "auction_purchase_delivery"
        );

        /*
         * Retained for recovery of transactions created by the previous
         * implementation. New deliveries do not use this key.
         */
        this.legacyDeliveryAmountKey = new NamespacedKey(
                plugin,
                "auction_purchase_delivery_amount"
        );
    }

    public void initialize() {
        database.getTransactions().execute(connection -> {
            try (Statement statement = connection.createStatement()) {
                statement.execute("""
                        CREATE TABLE IF NOT EXISTS ps_auction_reservations (
                            listing_id TEXT PRIMARY KEY,
                            buyer_uuid TEXT NOT NULL,
                            transaction_id TEXT NOT NULL UNIQUE,
                            reserved_at INTEGER NOT NULL
                        )
                        """);

                statement.execute("""
                        CREATE TABLE IF NOT EXISTS ps_auction_sales (
                            listing_id TEXT PRIMARY KEY,
                            transaction_id TEXT NOT NULL UNIQUE,
                            buyer_uuid TEXT NOT NULL,
                            seller_uuid TEXT NOT NULL,
                            completed_at INTEGER NOT NULL
                        )
                        """);
            }

            return null;
        });
    }

    @Override
    public ListingSnapshot getListing(UUID listingId) {
        Objects.requireNonNull(listingId, "listingId");

        AuctionListing listing = listings.findById(listingId).orElse(null);

        if (listing == null
                || listing.getStatus() != AuctionListingStatus.ACTIVE) {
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

            try (PreparedStatement existing = connection.prepareStatement("""
                    SELECT buyer_uuid, transaction_id
                    FROM ps_auction_reservations
                    WHERE listing_id = ?
                    """)) {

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

            String sellerUuid;

            try (PreparedStatement select = connection.prepareStatement("""
                    SELECT seller_uuid, status
                    FROM auction_listings
                    WHERE listing_id = ?
                    """)) {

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

            try (PreparedStatement escrow = connection.prepareStatement("""
                    SELECT 1
                    FROM item_escrow
                    WHERE transaction_id = ?
                      AND owner_uuid = ?
                      AND item_state = 'HELD'
                    LIMIT 1
                    """)) {

                escrow.setString(1, listingId.toString());
                escrow.setString(2, sellerUuid);

                try (ResultSet result = escrow.executeQuery()) {
                    if (!result.next()) {
                        return false;
                    }
                }
            }

            long now = System.currentTimeMillis();

            try (PreparedStatement update = connection.prepareStatement("""
                    UPDATE auction_listings
                    SET status = 'RESERVED', updated_at = ?
                    WHERE listing_id = ? AND status = 'ACTIVE'
                    """)) {

                update.setLong(1, now);
                update.setString(2, listingId.toString());

                if (update.executeUpdate() != 1) {
                    return false;
                }
            }

            try (PreparedStatement insert = connection.prepareStatement("""
                    INSERT INTO ps_auction_reservations (
                        listing_id,
                        buyer_uuid,
                        transaction_id,
                        reserved_at
                    ) VALUES (?, ?, ?, ?)
                    """)) {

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
            String status;
            try (PreparedStatement select = connection.prepareStatement("""
                    SELECT status
                    FROM auction_listings
                    WHERE listing_id = ?
                    """)) {
                select.setString(1, listingId.toString());
                try (ResultSet result = select.executeQuery()) {
                    if (!result.next()) {
                        return false;
                    }
                    status = result.getString("status");
                }
            }

            if (AuctionListingStatus.ACTIVE.name().equals(status)) {
                String reservedTransaction = null;
                try (PreparedStatement reservation = connection.prepareStatement("""
                        SELECT transaction_id
                        FROM ps_auction_reservations
                        WHERE listing_id = ?
                        """)) {
                    reservation.setString(1, listingId.toString());
                    try (ResultSet result = reservation.executeQuery()) {
                        if (result.next()) {
                            reservedTransaction = result.getString("transaction_id");
                        }
                    }
                }

                // Already released and its reservation has already been cleared.
                if (reservedTransaction == null) {
                    return true;
                }

                // Do not delete a reservation belonging to another purchase.
                if (!transactionId.toString().equals(reservedTransaction)) {
                    return false;
                }

                try (PreparedStatement delete = connection.prepareStatement("""
                        DELETE FROM ps_auction_reservations
                        WHERE listing_id = ? AND transaction_id = ?
                        """)) {
                    delete.setString(1, listingId.toString());
                    delete.setString(2, transactionId.toString());
                    return delete.executeUpdate() == 1;
                }
            }

            if (!AuctionListingStatus.RESERVED.name().equals(status)) {
                return false;
            }

            try (PreparedStatement reservation = connection.prepareStatement("""
                    SELECT transaction_id
                    FROM ps_auction_reservations
                    WHERE listing_id = ?
                    """)) {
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

            try (PreparedStatement update = connection.prepareStatement("""
                    UPDATE auction_listings
                    SET status = 'ACTIVE', updated_at = ?
                    WHERE listing_id = ? AND status = 'RESERVED'
                    """)) {
                update.setLong(1, System.currentTimeMillis());
                update.setString(2, listingId.toString());
                if (update.executeUpdate() != 1) {
                    return false;
                }
            }

            try (PreparedStatement delete = connection.prepareStatement("""
                    DELETE FROM ps_auction_reservations
                    WHERE listing_id = ? AND transaction_id = ?
                    """)) {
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

        if (amount <= 0
                || (debitPlayer == null && creditPlayer == null)) {
            return false;
        }

        UUID economyTransactionId = UUID.nameUUIDFromBytes(
                (requestId + ":" + operation)
                        .getBytes(StandardCharsets.UTF_8)
        );

        Money money = Money.of(amount);

        return database.getTransactions().execute(connection -> {

            Optional<EconomyTransaction> existing = transactions.find(
                    connection,
                    economyTransactionId
            );

            if (existing.isPresent()) {
                EconomyTransaction previous = existing.get();

                return previous.getStatus() == TransactionStatus.COMPLETED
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

    /**
     * Delivers the item only into empty storage slots.
     *
     * This deliberately avoids merging into existing stacks because
     * transaction-tagged items must be independently recoverable.
     */
    @Override
    public boolean deliverItem(
            UUID buyerId,
            ItemStack item,
            UUID transactionId
    ) {
        Objects.requireNonNull(buyerId, "buyerId");
        Objects.requireNonNull(item, "item");
        Objects.requireNonNull(transactionId, "transactionId");

        if (!Bukkit.isPrimaryThread()) {
            throw new IllegalStateException(
                    "Inventory delivery must run on the server thread."
            );
        }

        Player player = Bukkit.getPlayer(buyerId);
        if (player == null || !player.isOnline()
                || item.getType().isAir() || item.getAmount() <= 0) {
            return false;
        }

        int existingAmount = getDeliveryTokenAmount(player, transactionId);
        boolean hasExistingToken = hasAnyDeliveryToken(player, transactionId);

        if (hasExistingToken && existingAmount == item.getAmount()) {
            player.saveData();
            return true;
        }

        if (hasExistingToken) {
            /*
             * The earlier attempt left an incomplete tokenized delivery.
             * Remove that exact transaction's portion before reporting a
             * delivery failure. If removal cannot be verified, throw so the
             * service keeps the transaction pending instead of refunding
             * while an item may still be in the buyer's inventory.
             */
            boolean removed = removeTaggedItemsPersistently(
                    player,
                    transactionId
            );
            if (!removed || hasAnyDeliveryToken(player, transactionId)) {
                throw new IllegalStateException(
                        "Could not safely clear the partial auction delivery."
                );
            }
            return false;
        }

        PlayerInventory inventory = player.getInventory();
        ItemStack[] backup = cloneContents(inventory.getStorageContents());

        if (!canFit(inventory, item)) {
            return false;
        }

        try {
            int remaining = item.getAmount();
            ItemStack[] storage = inventory.getStorageContents();
            int maxStackSize = Math.min(
                    item.getMaxStackSize(),
                    inventory.getMaxStackSize()
            );

            for (int slot = 0; slot < storage.length && remaining > 0; slot++) {
                ItemStack existing = storage[slot];
                if (existing != null && !existing.getType().isAir()) {
                    continue;
                }

                int moved = Math.min(remaining, maxStackSize);
                ItemStack inserted = item.clone();
                inserted.setAmount(moved);
                inventory.setItem(
                        slot,
                        addDeliveryToken(inserted, transactionId)
                );
                remaining -= moved;
            }

            if (remaining != 0
                    || getDeliveryTokenAmount(player, transactionId)
                    != item.getAmount()) {
                restoreStorageContents(inventory, backup);
                player.saveData();
                return false;
            }

            player.saveData();
            return true;
        } catch (RuntimeException exception) {
            restoreStorageContents(inventory, backup);
            player.saveData();
            throw exception;
        }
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

        if (!Bukkit.isPrimaryThread()) {
            throw new IllegalStateException(
                    "Inventory recovery must run on the server thread."
            );
        }

        Player player = Bukkit.getPlayer(buyerId);
        if (player == null || !player.isOnline()) {
            return false;
        }

        int foundAmount = getDeliveryTokenAmount(player, transactionId);
        if (foundAmount != item.getAmount()) {
            return false;
        }

        return removeTaggedItemsPersistently(player, transactionId)
                && getDeliveryTokenAmount(player, transactionId) == 0;
    }

    @Override
    public boolean markListingSold(
            UUID listingId,
            UUID transactionId
    ) {
        Objects.requireNonNull(listingId, "listingId");
        Objects.requireNonNull(transactionId, "transactionId");

        return database.getTransactions().execute(connection -> {

            String existingTransaction;

            try (PreparedStatement existing = connection.prepareStatement("""
                    SELECT transaction_id
                    FROM ps_auction_sales
                    WHERE listing_id = ?
                    """)) {

                existing.setString(1, listingId.toString());

                try (ResultSet result = existing.executeQuery()) {
                    if (result.next()) {
                        existingTransaction = result.getString(
                                "transaction_id"
                        );

                        return transactionId.toString().equals(
                                existingTransaction
                        );
                    }
                }
            }

            String sellerUuid;
            String status;

            try (PreparedStatement select = connection.prepareStatement("""
                    SELECT seller_uuid, status
                    FROM auction_listings
                    WHERE listing_id = ?
                    """)) {

                select.setString(1, listingId.toString());

                try (ResultSet result = select.executeQuery()) {
                    if (!result.next()) {
                        return false;
                    }

                    sellerUuid = result.getString("seller_uuid");
                    status = result.getString("status");
                }
            }

            if (!AuctionListingStatus.RESERVED.name().equals(status)) {
                return false;
            }

            String buyerUuid;

            try (PreparedStatement reservation = connection.prepareStatement("""
                    SELECT buyer_uuid, transaction_id
                    FROM ps_auction_reservations
                    WHERE listing_id = ?
                    """)) {

                reservation.setString(1, listingId.toString());

                try (ResultSet result = reservation.executeQuery()) {
                    if (!result.next()
                            || !transactionId.toString().equals(
                                    result.getString("transaction_id")
                            )) {
                        return false;
                    }

                    buyerUuid = result.getString("buyer_uuid");
                }
            }

            long now = System.currentTimeMillis();

            try (PreparedStatement update = connection.prepareStatement("""
                    UPDATE auction_listings
                    SET status = 'SOLD', updated_at = ?
                    WHERE listing_id = ? AND status = 'RESERVED'
                    """)) {

                update.setLong(1, now);
                update.setString(2, listingId.toString());

                if (update.executeUpdate() != 1) {
                    return false;
                }
            }

            try (PreparedStatement consume = connection.prepareStatement("""
                    UPDATE item_escrow
                    SET item_state = 'CONSUMED', updated_at = ?
                    WHERE transaction_id = ?
                      AND owner_uuid = ?
                      AND item_state = 'HELD'
                    """)) {

                consume.setLong(1, now);
                consume.setString(2, listingId.toString());
                consume.setString(3, sellerUuid);

                if (consume.executeUpdate() != 1) {
                    throw new IllegalStateException(
                            "Could not consume the auction escrow item."
                    );
                }
            }

            try (PreparedStatement delete = connection.prepareStatement("""
                    DELETE FROM ps_auction_reservations
                    WHERE listing_id = ? AND transaction_id = ?
                    """)) {

                delete.setString(1, listingId.toString());
                delete.setString(2, transactionId.toString());

                if (delete.executeUpdate() != 1) {
                    throw new IllegalStateException(
                            "Could not clear the auction reservation."
                    );
                }
            }

            try (PreparedStatement insert = connection.prepareStatement("""
                    INSERT INTO ps_auction_sales (
                        listing_id,
                        transaction_id,
                        buyer_uuid,
                        seller_uuid,
                        completed_at
                    ) VALUES (?, ?, ?, ?, ?)
                    """)) {

                insert.setString(1, listingId.toString());
                insert.setString(2, transactionId.toString());
                insert.setString(3, buyerUuid);
                insert.setString(4, sellerUuid);
                insert.setLong(5, now);

                insert.executeUpdate();
            }

            return true;
        });
    }

    @Override
    public void finalizeDelivery(
            UUID buyerId,
            UUID transactionId
    ) {
        if (!Bukkit.isPrimaryThread()) {
            throw new IllegalStateException(
                    "Delivery cleanup must run on the server thread."
            );
        }

        Player player = Bukkit.getPlayer(buyerId);

        if (player == null || !player.isOnline()) {
            return;
        }

        removeDeliveryToken(player, transactionId);
        player.saveData();
    }

    private String resolvePlayerName(UUID playerId) {
        OfflinePlayer offlinePlayer = Bukkit.getOfflinePlayer(playerId);
        String name = offlinePlayer.getName();

        return name == null || name.isBlank()
                ? "Player-" + playerId.toString().substring(0, 8)
                : name;
    }

    /**
     * New delivery tokens contain only the transaction UUID.
     * The actual tagged stack amount is used during recovery.
     */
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

    /**
     * Checks only empty storage slots.
     *
     * Existing stacks are intentionally not considered because adding
     * transaction metadata to an existing stack would make rollback
     * unsafe.
     */
    private boolean canFit(
            PlayerInventory inventory,
            ItemStack incoming
    ) {
        if (incoming == null
                || incoming.getType().isAir()
                || incoming.getAmount() <= 0) {
            return false;
        }

        int emptySlots = 0;

        for (ItemStack existing : inventory.getStorageContents()) {
            if (existing == null || existing.getType().isAir()) {
                emptySlots++;
            }
        }

        int maxStackSize = Math.min(
                incoming.getMaxStackSize(),
                inventory.getMaxStackSize()
        );

        if (maxStackSize <= 0) {
            return false;
        }

        int requiredSlots = (
                incoming.getAmount() + maxStackSize - 1
        ) / maxStackSize;

        return emptySlots >= requiredSlots;
    }

    private static ItemStack[] cloneContents(ItemStack[] contents) {
        ItemStack[] cloned = new ItemStack[contents.length];

        for (int slot = 0; slot < contents.length; slot++) {
            cloned[slot] = contents[slot] == null
                    ? null
                    : contents[slot].clone();
        }

        return cloned;
    }

    private static void restoreStorageContents(
            PlayerInventory inventory,
            ItemStack[] contents
    ) {
        inventory.setStorageContents(cloneContents(contents));
    }

    /**
     * Counts all items marked for this transaction, including armor,
     * offhand and the cursor. Those inventory sections are separate in
     * Bukkit's PlayerInventory API, so inspect them explicitly.
     */
    private boolean hasAnyDeliveryToken(
            Player player,
            UUID transactionId
    ) {
        PlayerInventory inventory = player.getInventory();
        return containsDeliveryToken(inventory.getStorageContents(), transactionId)
                || containsDeliveryToken(inventory.getArmorContents(), transactionId)
                || containsDeliveryToken(inventory.getExtraContents(), transactionId)
                || hasDeliveryToken(player.getItemOnCursor(), transactionId);
    }

    private boolean containsDeliveryToken(
            ItemStack[] contents,
            UUID transactionId
    ) {
        for (ItemStack item : contents) {
            if (hasDeliveryToken(item, transactionId)) {
                return true;
            }
        }
        return false;
    }

    private int getDeliveryTokenAmount(
            Player player,
            UUID transactionId
    ) {
        PlayerInventory inventory = player.getInventory();
        int amount = 0;
        amount += countTaggedItems(inventory.getStorageContents(), transactionId);
        amount += countTaggedItems(inventory.getArmorContents(), transactionId);
        amount += countTaggedItems(inventory.getExtraContents(), transactionId);
        amount += getTaggedAmount(player.getItemOnCursor(), transactionId);
        return amount;
    }

    private int countTaggedItems(
            ItemStack[] contents,
            UUID transactionId
    ) {
        int amount = 0;
        for (ItemStack item : contents) {
            amount += getTaggedAmount(item, transactionId);
        }
        return amount;
    }

    private int getTaggedAmount(ItemStack item, UUID transactionId) {
        if (!hasDeliveryToken(item, transactionId)) {
            return 0;
        }

        Integer legacyAmount = item.getItemMeta()
                .getPersistentDataContainer()
                .get(
                        legacyDeliveryAmountKey,
                        PersistentDataType.INTEGER
                );
        return legacyAmount == null ? item.getAmount() : legacyAmount;
    }

    /**
     * Removes only the delivered portion of each stack. New deliveries are
     * placed into empty slots, so the whole tagged stack belongs to this
     * transaction. Legacy merged stacks retain their pre-purchase amount.
     * All inventory sections are backed up and restored on failure.
     */
    private boolean removeTaggedItemsPersistently(
            Player player,
            UUID transactionId
    ) {
        PlayerInventory inventory = player.getInventory();
        ItemStack[] storageBackup = cloneContents(inventory.getStorageContents());
        ItemStack[] armorBackup = cloneContents(inventory.getArmorContents());
        ItemStack[] extraBackup = cloneContents(inventory.getExtraContents());
        ItemStack cursorBackup = cloneItem(player.getItemOnCursor());

        ItemStack[] storageUpdated = stripTransactionItems(
                storageBackup, transactionId
        );
        ItemStack[] armorUpdated = stripTransactionItems(
                armorBackup, transactionId
        );
        ItemStack[] extraUpdated = stripTransactionItems(
                extraBackup, transactionId
        );
        ItemStack cursorUpdated = stripTransactionItem(
                cursorBackup, transactionId
        );

        boolean found = getDeliveryTokenAmount(player, transactionId) > 0;
        if (!found) {
            return false;
        }

        try {
            inventory.setStorageContents(storageUpdated);
            inventory.setArmorContents(armorUpdated);
            inventory.setExtraContents(extraUpdated);
            player.setItemOnCursor(cursorUpdated);
            player.saveData();

            if (getDeliveryTokenAmount(player, transactionId) == 0) {
                return true;
            }

            restoreInventorySnapshot(
                    player,
                    storageBackup,
                    armorBackup,
                    extraBackup,
                    cursorBackup
            );
            return false;
        } catch (RuntimeException exception) {
            restoreInventorySnapshot(
                    player,
                    storageBackup,
                    armorBackup,
                    extraBackup,
                    cursorBackup
            );
            throw exception;
        }
    }

    private ItemStack[] stripTransactionItems(
            ItemStack[] contents,
            UUID transactionId
    ) {
        ItemStack[] updated = cloneContents(contents);
        for (int slot = 0; slot < updated.length; slot++) {
            updated[slot] = stripTransactionItem(
                    updated[slot], transactionId
            );
        }
        return updated;
    }

    private ItemStack stripTransactionItem(
            ItemStack item,
            UUID transactionId
    ) {
        if (!hasDeliveryToken(item, transactionId)) {
            return cloneItem(item);
        }

        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            throw new IllegalStateException(
                    "Tagged auction item has no item metadata."
            );
        }

        Integer legacyAmount = meta.getPersistentDataContainer().get(
                legacyDeliveryAmountKey,
                PersistentDataType.INTEGER
        );

        if (legacyAmount == null) {
            return null;
        }
        if (legacyAmount <= 0 || legacyAmount > item.getAmount()) {
            throw new IllegalStateException(
                    "Invalid legacy auction delivery amount for "
                            + transactionId
            );
        }

        int remaining = item.getAmount() - legacyAmount;
        if (remaining == 0) {
            return null;
        }

        ItemStack restored = item.clone();
        ItemMeta restoredMeta = restored.getItemMeta();
        if (restoredMeta == null) {
            throw new IllegalStateException(
                    "Could not restore legacy auction item metadata."
            );
        }
        restoredMeta.getPersistentDataContainer().remove(deliveryKey);
        restoredMeta.getPersistentDataContainer().remove(
                legacyDeliveryAmountKey
        );
        restored.setItemMeta(restoredMeta);
        restored.setAmount(remaining);
        return restored;
    }

    private static ItemStack cloneItem(ItemStack item) {
        return item == null ? null : item.clone();
    }

    private void restoreInventorySnapshot(
            Player player,
            ItemStack[] storage,
            ItemStack[] armor,
            ItemStack[] extra,
            ItemStack cursor
    ) {
        PlayerInventory inventory = player.getInventory();
        inventory.setStorageContents(cloneContents(storage));
        inventory.setArmorContents(cloneContents(armor));
        inventory.setExtraContents(cloneContents(extra));
        player.setItemOnCursor(cloneItem(cursor));
        player.saveData();
    }

    private boolean hasDeliveryToken(
            ItemStack item,
            UUID transactionId
    ) {
        if (item == null
                || item.getType().isAir()
                || !item.hasItemMeta()) {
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
        inventory.setStorageContents(clearDeliveryTokens(
                inventory.getStorageContents(), transactionId
        ));
        inventory.setArmorContents(clearDeliveryTokens(
                inventory.getArmorContents(), transactionId
        ));
        inventory.setExtraContents(clearDeliveryTokens(
                inventory.getExtraContents(), transactionId
        ));

        ItemStack cursor = player.getItemOnCursor();
        if (hasDeliveryToken(cursor, transactionId)) {
            player.setItemOnCursor(clearDeliveryToken(cursor));
        }
    }

    private ItemStack[] clearDeliveryTokens(
            ItemStack[] contents,
            UUID transactionId
    ) {
        ItemStack[] cleaned = cloneContents(contents);
        for (int slot = 0; slot < cleaned.length; slot++) {
            if (hasDeliveryToken(cleaned[slot], transactionId)) {
                cleaned[slot] = clearDeliveryToken(cleaned[slot]);
            }
        }
        return cleaned;
    }

    private ItemStack clearDeliveryToken(ItemStack item) {
        if (item == null || !item.hasItemMeta()) {
            return item;
        }
        ItemStack cleaned = item.clone();
        ItemMeta meta = cleaned.getItemMeta();
        if (meta == null) {
            return cleaned;
        }
        meta.getPersistentDataContainer().remove(deliveryKey);
        meta.getPersistentDataContainer().remove(legacyDeliveryAmountKey);
        cleaned.setItemMeta(meta);
        return cleaned;
    }

                }
