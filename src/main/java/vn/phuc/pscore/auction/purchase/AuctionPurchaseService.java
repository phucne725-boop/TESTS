package vn.phuc.pscore.auction.purchase;

import org.bukkit.Bukkit;
import org.bukkit.inventory.ItemStack;

import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Executes AH purchases as a durable, retryable transaction.
 * Every external side effect is idempotent and followed by a database
 * checkpoint. A crash between the side effect and checkpoint is safe because
 * the same operation is replayed with the same transaction UUID.
 */
public final class AuctionPurchaseService {

    private static final int RECOVERY_LIMIT = 1000;

    private final AuctionPurchaseGateway gateway;
    private final AuctionPurchaseHistoryRepository history;
    private final AuctionPurchaseLockManager lockManager;

    public AuctionPurchaseService(
            AuctionPurchaseGateway gateway,
            AuctionPurchaseHistoryRepository history,
            AuctionPurchaseLockManager lockManager
    ) {
        this.gateway = Objects.requireNonNull(gateway, "gateway");
        this.history = Objects.requireNonNull(history, "history");
        this.lockManager = Objects.requireNonNull(
                lockManager,
                "lockManager"
        );
    }

    public AuctionPurchaseResult purchase(AuctionPurchaseRequest request) {
        Objects.requireNonNull(request, "request");

        if (!Bukkit.isPrimaryThread()) {
            return AuctionPurchaseResult.failure(
                    "AH purchases must be processed on the server thread."
            );
        }

        try {
            Optional<AuctionPurchaseRecord> previous =
                    history.findByRequestId(request.requestId());
            if (previous.isPresent()) {
                return existingRequestResult(previous.get(), request);
            }

            try (AuctionPurchaseLockManager.LockHandle ignored =
                         lockManager.acquire(request.listingId())) {
                return executeNewPurchase(request);
            }
        } catch (Exception exception) {
            return AuctionPurchaseResult.failure(
                    "Could not start purchase: " + safeMessage(exception)
            );
        }
    }

    private AuctionPurchaseResult executeNewPurchase(
            AuctionPurchaseRequest request
    ) {
        Optional<AuctionPurchaseRecord> duplicate =
                history.findByRequestId(request.requestId());
        if (duplicate.isPresent()) {
            return existingRequestResult(duplicate.get(), request);
        }

        AuctionPurchaseGateway.ListingSnapshot listing;
        try {
            listing = gateway.getListing(request.listingId());
        } catch (Exception exception) {
            return AuctionPurchaseResult.failure(
                    "Could not load listing: " + safeMessage(exception)
            );
        }

        if (listing == null) {
            return AuctionPurchaseResult.failure("Listing does not exist.");
        }
        if (!listing.listingId().equals(request.listingId())) {
            return AuctionPurchaseResult.failure(
                    "Listing identifier mismatch."
            );
        }
        if (listing.sellerId().equals(request.buyerId())) {
            return AuctionPurchaseResult.failure(
                    "You cannot purchase your own listing."
            );
        }

        ItemStack item = listing.item();
        long now = System.currentTimeMillis();
        AuctionPurchaseRecord record = new AuctionPurchaseRecord(
                request.requestId(),
                listing.listingId(),
                request.buyerId(),
                listing.sellerId(),
                item.getType().getKey().toString(),
                item.getAmount(),
                listing.price(),
                Base64.getEncoder().encodeToString(item.serializeAsBytes()),
                AuctionPurchaseStatus.PENDING,
                AuctionPurchaseStage.CREATED,
                false,
                "",
                now,
                now
        );

        try {
            if (!history.insertIfAbsent(record)) {
                return history.findByRequestId(request.requestId())
                        .map(existing -> existingRequestResult(existing, request))
                        .orElseGet(() -> AuctionPurchaseResult.failure(
                                "Could not create purchase record."
                        ));
            }
        } catch (Exception exception) {
            return AuctionPurchaseResult.failure(
                    "Could not save purchase record: "
                            + safeMessage(exception)
            );
        }

        return continuePurchase(record);
    }

    private AuctionPurchaseResult continuePurchase(
            AuctionPurchaseRecord initialRecord
    ) {
        AuctionPurchaseRecord record = initialRecord;

        if (record.status() != AuctionPurchaseStatus.PENDING) {
            return resultForExisting(record);
        }
        if (record.rollbackRequested()) {
            return completeRollback(record);
        }

        ItemStack item;
        try {
            item = deserializeItem(record);
        } catch (Exception exception) {
            return markNeedsReview(
                    record,
                    "Stored purchase item cannot be decoded: "
                            + safeMessage(exception)
            );
        }

        while (true) {
            switch (record.stage()) {
                case CREATED -> {
                    boolean reserved;
                    try {
                        reserved = gateway.reserveListing(
                                record.listingId(),
                                record.buyerId(),
                                record.requestId()
                        );
                    } catch (Exception exception) {
                        return keepPending(
                                record,
                                "Listing reservation result is unknown: "
                                        + safeMessage(exception)
                        );
                    }

                    if (!reserved) {
                        return finishTerminal(
                                record,
                                AuctionPurchaseStatus.FAILED,
                                "Listing is no longer available."
                        );
                    }
                    record = checkpoint(record,
                            AuctionPurchaseStage.LISTING_RESERVED);
                    if (record == null) {
                        return pendingResult(
                                initialRecord,
                                "Reservation completed; checkpoint will be retried."
                        );
                    }
                }

                case LISTING_RESERVED -> {
                    boolean debited;
                    try {
                        debited = gateway.debitBuyer(
                                record.buyerId(),
                                record.price(),
                                record.requestId()
                        );
                    } catch (Exception exception) {
                        return keepPending(
                                record,
                                "Buyer payment result is unknown: "
                                        + safeMessage(exception)
                        );
                    }

                    if (!debited) {
                        return requestRollback(
                                record,
                                "Buyer payment failed or the balance is insufficient."
                        );
                    }
                    record = checkpoint(record,
                            AuctionPurchaseStage.BUYER_DEBITED);
                    if (record == null) {
                        return pendingResult(
                                initialRecord,
                                "Payment completed; checkpoint will be retried."
                        );
                    }
                }

                case BUYER_DEBITED -> {
                    boolean delivered;
                    try {
                        delivered = gateway.deliverItem(
                                record.buyerId(),
                                item,
                                record.requestId()
                        );
                    } catch (Exception exception) {
                        return keepPending(
                                record,
                                "Item delivery result is unknown: "
                                        + safeMessage(exception)
                        );
                    }

                    if (!delivered) {
                        return requestRollback(
                                record,
                                "Could not deliver the item. The buyer will be refunded."
                        );
                    }
                    record = checkpoint(record,
                            AuctionPurchaseStage.ITEM_DELIVERED);
                    if (record == null) {
                        return pendingResult(
                                initialRecord,
                                "Item delivered; checkpoint will be retried."
                        );
                    }
                }

                case ITEM_DELIVERED -> {
                    boolean credited;
                    try {
                        credited = gateway.creditSeller(
                                record.sellerId(),
                                record.price(),
                                record.requestId()
                        );
                    } catch (Exception exception) {
                        return keepPending(
                                record,
                                "Seller payment result is unknown: "
                                        + safeMessage(exception)
                        );
                    }

                    if (!credited) {
                        return requestRollback(
                                record,
                                "Could not credit the seller. The purchase will be rolled back."
                        );
                    }
                    record = checkpoint(record,
                            AuctionPurchaseStage.SELLER_CREDITED);
                    if (record == null) {
                        return pendingResult(
                                initialRecord,
                                "Seller payment completed; checkpoint will be retried."
                        );
                    }
                }

                case SELLER_CREDITED -> {
                    boolean sold;
                    try {
                        sold = gateway.markListingSold(
                                record.listingId(),
                                record.requestId()
                        );
                    } catch (Exception exception) {
                        return keepPending(
                                record,
                                "Listing completion result is unknown: "
                                        + safeMessage(exception)
                        );
                    }

                    if (!sold) {
                        return requestRollback(
                                record,
                                "Could not finalize the listing. The purchase will be rolled back."
                        );
                    }
                    record = checkpoint(record,
                            AuctionPurchaseStage.LISTING_SOLD);
                    if (record == null) {
                        return pendingResult(
                                initialRecord,
                                "Sale completed; checkpoint will be retried."
                        );
                    }
                }

                case LISTING_SOLD -> {
                    return finishSuccessfulPurchase(record);
                }
            }
        }
    }

    private AuctionPurchaseRecord checkpoint(
            AuctionPurchaseRecord record,
            AuctionPurchaseStage stage
    ) {
        AuctionPurchaseRecord updated = record.withStage(
                stage,
                System.currentTimeMillis()
        );
        try {
            return history.update(updated) ? updated : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    private AuctionPurchaseResult requestRollback(
            AuctionPurchaseRecord record,
            String reason
    ) {
        AuctionPurchaseRecord rollback = record.withRollbackRequested(
                reason,
                System.currentTimeMillis()
        );
        try {
            if (!history.update(rollback)) {
                return pendingResult(
                        record,
                        reason + " Rollback intent could not be saved yet."
                );
            }
        } catch (Exception exception) {
            return pendingResult(
                    record,
                    reason + " Rollback intent save failed: "
                            + safeMessage(exception)
            );
        }
        return completeRollback(rollback);
    }

    private AuctionPurchaseResult completeRollback(
            AuctionPurchaseRecord record
    ) {
        UUID transactionId = record.requestId();

        if (record.reached(AuctionPurchaseStage.SELLER_CREDITED)) {
            try {
                if (!gateway.withdrawSeller(
                        record.sellerId(),
                        record.price(),
                        transactionId
                )) {
                    return pendingResult(
                            record,
                            "Seller payment reversal is still pending."
                    );
                }
            } catch (Exception exception) {
                return pendingResult(
                        record,
                        "Seller payment reversal failed: "
                                + safeMessage(exception)
                );
            }
        }

        if (record.reached(AuctionPurchaseStage.ITEM_DELIVERED)) {
            try {
                if (!gateway.reclaimDeliveredItem(
                        record.buyerId(),
                        deserializeItem(record),
                        transactionId
                )) {
                    return pendingResult(
                            record,
                            "Delivered item must be recovered before refunding."
                    );
                }
            } catch (Exception exception) {
                return pendingResult(
                        record,
                        "Could not recover delivered item: "
                                + safeMessage(exception)
                );
            }
        }

        if (record.reached(AuctionPurchaseStage.BUYER_DEBITED)) {
            try {
                if (!gateway.refundBuyer(
                        record.buyerId(),
                        record.price(),
                        transactionId
                )) {
                    return pendingResult(
                            record,
                            "Buyer refund is still pending."
                    );
                }
            } catch (Exception exception) {
                return pendingResult(
                        record,
                        "Buyer refund failed: " + safeMessage(exception)
                );
            }
        }

        if (record.reached(AuctionPurchaseStage.LISTING_RESERVED)) {
            try {
                if (!gateway.releaseListing(
                        record.listingId(),
                        transactionId
                )) {
                    return pendingResult(
                            record,
                            "Listing release is still pending."
                    );
                }
            } catch (Exception exception) {
                return pendingResult(
                        record,
                        "Could not release listing: " + safeMessage(exception)
                );
            }
        }

        AuctionPurchaseStatus finalStatus =
                record.reached(AuctionPurchaseStage.BUYER_DEBITED)
                        ? AuctionPurchaseStatus.REFUNDED
                        : AuctionPurchaseStatus.FAILED;

        AuctionPurchaseRecord completed = record.withStatus(
                finalStatus,
                System.currentTimeMillis()
        );
        try {
            if (!history.update(completed)) {
                return pendingResult(
                        record,
                        "Rollback completed; final history checkpoint is pending."
                );
            }
        } catch (Exception exception) {
            return pendingResult(
                    record,
                    "Rollback completed; history save failed: "
                            + safeMessage(exception)
            );
        }

        return new AuctionPurchaseResult(
                finalStatus,
                completed.lastError().isBlank()
                        ? "Purchase was rolled back."
                        : completed.lastError(),
                completed
        );
    }

    private AuctionPurchaseResult finishSuccessfulPurchase(
            AuctionPurchaseRecord record
    ) {
        AuctionPurchaseRecord completed = record.withStatus(
                AuctionPurchaseStatus.SUCCESS,
                System.currentTimeMillis()
        );
        try {
            if (!history.update(completed)) {
                return pendingResult(
                        record,
                        "Purchase completed; final history checkpoint is pending."
                );
            }
        } catch (Exception exception) {
            return pendingResult(
                    record,
                    "Purchase completed; history save failed: "
                            + safeMessage(exception)
            );
        }

        // A leftover PDC token is harmless; it is removed after SUCCESS is durable.
        try {
            gateway.finalizeDelivery(
                    completed.buyerId(),
                    completed.requestId()
            );
        } catch (Exception ignored) {
            // Recovery listener retries token cleanup when the buyer next joins.
        }

        return AuctionPurchaseResult.success(completed);
    }

    private AuctionPurchaseResult finishTerminal(
            AuctionPurchaseRecord record,
            AuctionPurchaseStatus status,
            String message
    ) {
        AuctionPurchaseRecord updated = record.withError(
                message,
                System.currentTimeMillis()
        ).withStatus(status, System.currentTimeMillis());
        try {
            if (!history.update(updated)) {
                return pendingResult(
                        record,
                        message + " Final history checkpoint is pending."
                );
            }
        } catch (Exception exception) {
            return pendingResult(
                    record,
                    message + " History save failed: " + safeMessage(exception)
            );
        }
        return new AuctionPurchaseResult(status, message, updated);
    }

    private AuctionPurchaseResult keepPending(
            AuctionPurchaseRecord record,
            String message
    ) {
        AuctionPurchaseRecord updated = record.withError(
                message,
                System.currentTimeMillis()
        );
        try {
            if (history.update(updated)) {
                return AuctionPurchaseResult.pending(message, updated);
            }
        } catch (Exception ignored) {
            // Keep the original pending record. The gateway operation is replay-safe.
        }
        return AuctionPurchaseResult.pending(message, record);
    }

    private AuctionPurchaseResult markNeedsReview(
            AuctionPurchaseRecord record,
            String message
    ) {
        AuctionPurchaseRecord updated = record.withError(
                message,
                System.currentTimeMillis()
        ).withStatus(
                AuctionPurchaseStatus.NEEDS_REVIEW,
                System.currentTimeMillis()
        );
        try {
            history.update(updated);
        } catch (Exception ignored) {
            // Logically unresolved; it remains PENDING if the update did not commit.
        }
        return AuctionPurchaseResult.needsReview(message, updated);
    }

    /**
     * Retries pending purchases for a buyer on the main thread after login.
     * Successful records are also used to clean up any leftover delivery token.
     */
    public RecoverySummary recoverFor(UUID buyerId) {
        Objects.requireNonNull(buyerId, "buyerId");
        if (!Bukkit.isPrimaryThread()) {
            throw new IllegalStateException(
                    "Auction purchase recovery must run on the server thread."
            );
        }

        int completed = 0;
        int refunded = 0;
        int failed = 0;
        int pending = 0;
        int needsReview = 0;

        List<AuctionPurchaseRecord> unresolved =
                history.findPendingByBuyer(buyerId, RECOVERY_LIMIT);

        for (AuctionPurchaseRecord unresolvedRecord : unresolved) {
            try (AuctionPurchaseLockManager.LockHandle ignored =
                         lockManager.acquire(unresolvedRecord.listingId())) {
                Optional<AuctionPurchaseRecord> latest =
                        history.findByRequestId(unresolvedRecord.requestId());
                if (latest.isEmpty()
                        || latest.get().status() != AuctionPurchaseStatus.PENDING) {
                    continue;
                }

                AuctionPurchaseResult result = continuePurchase(latest.get());
                switch (result.status()) {
                    case SUCCESS -> completed++;
                    case REFUNDED -> refunded++;
                    case FAILED -> failed++;
                    case PENDING -> pending++;
                    case NEEDS_REVIEW -> { /* counted from stored history below */ }
                }
            } catch (Exception exception) {
                pending++;
            }
        }

        for (AuctionPurchaseRecord successful :
                history.findSuccessfulByBuyer(buyerId, RECOVERY_LIMIT)) {
            try {
                gateway.finalizeDelivery(
                        successful.buyerId(),
                        successful.requestId()
                );
            } catch (Exception ignored) {
                // A token cleanup failure cannot change the completed sale.
            }
        }

        for (AuctionPurchaseRecord recent :
                history.findByPlayer(buyerId, RECOVERY_LIMIT, 0)) {
            if (buyerId.equals(recent.buyerId())
                    && recent.status() == AuctionPurchaseStatus.NEEDS_REVIEW) {
                needsReview++;
            }
        }

        return new RecoverySummary(
                completed,
                refunded,
                failed,
                pending,
                needsReview
        );
    }

    private AuctionPurchaseResult pendingResult(
            AuctionPurchaseRecord record,
            String message
    ) {
        return AuctionPurchaseResult.pending(message, record);
    }

    private AuctionPurchaseResult existingRequestResult(
            AuctionPurchaseRecord existing,
            AuctionPurchaseRequest request
    ) {
        if (!existing.matches(request)) {
            return AuctionPurchaseResult.failure(
                    "Request ID has already been used."
            );
        }
        return resultForExisting(existing);
    }

    private AuctionPurchaseResult resultForExisting(
            AuctionPurchaseRecord existing
    ) {
        return switch (existing.status()) {
            case SUCCESS -> AuctionPurchaseResult.success(existing);
            case PENDING -> AuctionPurchaseResult.pending(
                    existing.lastError().isBlank()
                            ? "Purchase is awaiting reconciliation."
                            : existing.lastError(),
                    existing
            );
            case NEEDS_REVIEW -> AuctionPurchaseResult.needsReview(
                    existing.lastError().isBlank()
                            ? "Purchase requires manual reconciliation."
                            : existing.lastError(),
                    existing
            );
            case FAILED, REFUNDED -> new AuctionPurchaseResult(
                    existing.status(),
                    existing.lastError().isBlank()
                            ? "This purchase was already processed."
                            : existing.lastError(),
                    existing
            );
        };
    }

    private static ItemStack deserializeItem(AuctionPurchaseRecord record) {
        if (record.itemData().isBlank()) {
            throw new IllegalStateException(
                    "Purchase record has no serialized item snapshot."
            );
        }
        byte[] serialized = Base64.getDecoder().decode(record.itemData());
        ItemStack item = ItemStack.deserializeBytes(serialized);
        if (item == null || item.getType().isAir()
                || item.getAmount() != record.itemAmount()
                || !item.getType().getKey().toString().equals(record.itemType())) {
            throw new IllegalStateException(
                    "Serialized purchase item does not match its journal record."
            );
        }
        return item;
    }

    private static String safeMessage(Exception exception) {
        String message = exception.getMessage();
        return message == null || message.isBlank()
                ? exception.getClass().getSimpleName()
                : message;
    }

    public record RecoverySummary(
            int completed,
            int refunded,
            int failed,
            int pending,
            int needsReview
    ) {
    }
                        }
