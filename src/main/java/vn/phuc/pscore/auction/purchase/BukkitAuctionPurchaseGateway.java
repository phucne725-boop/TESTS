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

/** Bukkit/SQLite implementation of the idempotent purchase gateway. */
public final class BukkitAuctionPurchaseGateway
        implements AuctionPurchaseGateway {

    private static final String RESERVATION_TABLE =
            "ps_auction_reservations";
    private static final String SALES_TABLE = "ps_auction_sales";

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
        this.listings = Objects.requireNonNull(listings, "listings");
        this.accounts = new SqliteAccountRepository();
        this.transactions = new SqliteTransactionRepository();
        this.deliveryKey = new NamespacedKey(
                plugin,
                "auction_purchase_delivery"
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
                        listing_id, buyer_uuid, transaction_id, reserved_at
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
    public boolean releaseListing(UUID listingId, UUID transactionId) {
        Objects.requireNonNull(listingId, "listingId");
        Objects.requireNonNull(transactionId, "transactionId");

        return database.getTransactions().execute(connection -> {
            String status;
            try (PreparedStatement select = connection.prepareStatement("""
                    SELECT status FROM auction_listings WHERE listing_id = ?
                    """)) {
                select.setString(1, listingId.toString());
                try (ResultSet result = select.executeQuery()) {
                    if (!result.next()) {
                        return false;
                    }
                    status = result.getString("status");
                }
            }

            // Idempotent replay after a previous release committed.
            if (AuctionListingStatus.ACTIVE.name().equals(status)) {
                return true;
            }
            if (!AuctionListingStatus.RESERVED.name().equals(status)) {
                return false;
            }

            try (PreparedStatement reservation = connection.prepareStatement("""
                    SELECT transaction_id FROM ps_auction_reservations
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
    public boolean debitBuyer(UUID buyerId, long amount, UUID transactionId) {
        return applyMoneyOperation(
                buyerId, null, amount, transactionId,
                "buyer-debit", TransactionType.AUCTION_PURCHASE,
                "Thanh toán mua vật phẩm AH", true
        );
    }

    @Override
    public boolean refundBuyer(UUID buyerId, long amount, UUID transactionId) {
        return applyMoneyOperation(
                null, buyerId, amount, transactionId,
                "buyer-refund", TransactionType.AUCTION_PURCHASE,
                "Hoàn tiền giao dịch AH", false
        );
    }

    @Override
    public boolean creditSeller(UUID sellerId, long amount, UUID transactionId) {
        return applyMoneyOperation(
                null, sellerId, amount, transactionId,
                "seller-credit", TransactionType.AUCTION_SALE,
                "Nhận tiền bán vật phẩm AH", false
        );
    }

    @Override
    public boolean withdrawSeller(UUID sellerId, long amount, UUID transactionId) {
        return applyMoneyOperation(
                sellerId, null, amount, transactionId,
                "seller-reversal", TransactionType.AUCTION_SALE,
                "Thu hồi khoản thanh toán AH", true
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
            Optional<EconomyTransaction> existing = transactions.find(
                    connection,
                    economyTransactionId
            );
            if (existing.isPresent()) {
                EconomyTransaction previous = existing.get();
                return previous.getStatus() == TransactionStatus.COMPLETED
                        && previous.getType() == type
                        && previous.getAmount().equals(money)
                        && Objects.equals(previous.getSourcePlayer(), debitPlayer)
                        && Objects.equals(previous.getTargetPlayer(), creditPlayer);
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
                        || !accounts.debit(connection, debitPlayer, money, now)) {
                    return false;
                }
            } else {
                if (creditPlayer == null) {
                    return false;
                }
                accounts.credit(connection, creditPlayer, money, now);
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

        if (!Bukkit.isPrimaryThread()) {
            throw new IllegalStateException("Inventory delivery must run on the server thread.");
        }
        Player player = Bukkit.getPlayer(buyerId);
        if (player == null || !player.isOnline()
                || item.getType().isAir() || item.getAmount() <= 0) {
            return false;
        }
        int existingTaggedAmount = getDeliveryTokenAmount(player, transactionId);
        if (existingTaggedAmount > 0) {
            if (existingTaggedAmount == item.getAmount()) {
                // Retry the save in case the previous call crashed after insertion.
                player.saveData();
                return true;
            }
            // A partial insertion is never treated as a completed delivery.
            removeTaggedItemsPersistently(player, transactionId);
        }

        ItemStack tagged = addDeliveryToken(item, transactionId);
        PlayerInventory inventory = player.getInventory();
        if (!canFit(inventory, tagged)) {
            return false;
        }

        Map<Integer, ItemStack> leftovers = inventory.addItem(tagged);
        if (!leftovers.isEmpty()) {
            removeTaggedItemsPersistently(player, transactionId);
            return false;
        }

        // Persist the item with its transaction token before advancing the DB checkpoint.
        player.saveData();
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

        if (!Bukkit.isPrimaryThread()) {
            throw new IllegalStateException("Inventory recovery must run on the server thread.");
        }
        Player player = Bukkit.getPlayer(buyerId);
        if (player == null || !player.isOnline()) {
            return false;
        }

        int foundAmount = getDeliveryTokenAmount(player, transactionId);

        // The token may already have been removed by an earlier rollback attempt.
        if (foundAmount == 0) {
            return true;
        }
        if (foundAmount != item.getAmount()) {
            return false;
        }

        removeTaggedItemsPersistently(player, transactionId);
        return true;
    }

    @Override
    public boolean markListingSold(UUID listingId, UUID transactionId) {
        Objects.requireNonNull(listingId, "listingId");
        Objects.requireNonNull(transactionId, "transactionId");

        return database.getTransactions().execute(connection -> {
            String existingTransaction;
            try (PreparedStatement existing = connection.prepareStatement("""
                    SELECT transaction_id FROM ps_auction_sales
                    WHERE listing_id = ?
                    """)) {
                existing.setString(1, listingId.toString());
                try (ResultSet result = existing.executeQuery()) {
                    if (result.next()) {
                        existingTransaction = result.getString("transaction_id");
                        return transactionId.toString().equals(existingTransaction);
                    }
                }
            }

            String sellerUuid;
            String status;
            try (PreparedStatement select = connection.prepareStatement("""
                    SELECT seller_uuid, status FROM auction_listings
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
                        listing_id, transaction_id, buyer_uuid,
                        seller_uuid, completed_at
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
    public void finalizeDelivery(UUID buyerId, UUID transactionId) {
        if (!Bukkit.isPrimaryThread()) {
            throw new IllegalStateException("Delivery cleanup must run on the server thread.");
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

    private ItemStack addDeliveryToken(ItemStack source, UUID transactionId) {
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

    private boolean canFit(PlayerInventory inventory, ItemStack incoming) {
        ItemStack[] simulated = inventory.getStorageContents();
        int remaining = incoming.getAmount();
        int maxStackSize = Math.min(
                incoming.getMaxStackSize(),
                inventory.getMaxStackSize()
        );

        for (ItemStack existing : simulated) {
            if (existing == null || existing.getType().isAir()
                    || !existing.isSimilar(incoming)) {
                continue;
            }
            int slotLimit = Math.min(existing.getMaxStackSize(), maxStackSize);
            int moved = Math.min(
                    remaining,
                    Math.max(0, slotLimit - existing.getAmount())
            );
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
            int moved = Math.min(remaining, maxStackSize);
            simulated[slot] = incoming.clone();
            simulated[slot].setAmount(moved);
            remaining -= moved;
            if (remaining <= 0) {
                return true;
            }
        }
        return remaining <= 0;
    }

    private int getDeliveryTokenAmount(Player player, UUID transactionId) {
        int amount = 0;
        for (ItemStack item : player.getInventory().getStorageContents()) {
            if (hasDeliveryToken(item, transactionId)) {
                amount += item.getAmount();
            }
        }
        return amount;
    }

    /**
     * Removes all stacks carrying this transaction token and persists that
     * removal. If saveData throws, the in-memory stacks are restored so a
     * later retry can safely inspect and remove them again.
     */
    private void removeTaggedItemsPersistently(
            Player player,
            UUID transactionId
    ) {
        PlayerInventory inventory = player.getInventory();
        ItemStack[] contents = inventory.getStorageContents();
        ItemStack[] backup = new ItemStack[contents.length];
        boolean found = false;

        for (int slot = 0; slot < contents.length; slot++) {
            if (hasDeliveryToken(contents[slot], transactionId)) {
                backup[slot] = contents[slot].clone();
                inventory.setItem(slot, null);
                found = true;
            }
        }

        if (!found) {
            return;
        }

        try {
            player.saveData();
        } catch (RuntimeException exception) {
            for (int slot = 0; slot < backup.length; slot++) {
                if (backup[slot] != null) {
                    inventory.setItem(slot, backup[slot]);
                }
            }
            throw exception;
        }
    }

    private boolean hasDeliveryToken(Player player, UUID transactionId) {
        return getDeliveryTokenAmount(player, transactionId) > 0;
    }

    private boolean hasDeliveryToken(ItemStack item, UUID transactionId) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return false;
        }
        String stored = item.getItemMeta()
                .getPersistentDataContainer()
                .get(deliveryKey, PersistentDataType.STRING);
        return transactionId.toString().equals(stored);
    }

    private void removeDeliveryToken(Player player, UUID transactionId) {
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
