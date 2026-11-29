package vn.phuc.pscore.auction.purchase;

import org.bukkit.inventory.ItemStack;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public final class AuctionPurchaseService {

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
                lockManager, "lockManager");
    }

    public AuctionPurchaseResult purchase(
            AuctionPurchaseRequest request
    ) {
        Objects.requireNonNull(request, "request");

        try {
            Optional<AuctionPurchaseRecord> previous =
                    history.findByRequestId(request.requestId());

            if (previous.isPresent()) {
                return existingRequestResult(previous.get(), request);
            }

            try (AuctionPurchaseLockManager.LockHandle ignored =
                         lockManager.acquire(request.listingId())) {
                return executeLocked(request);
            }

        } catch (Exception exception) {
            return AuctionPurchaseResult.failure(
                    "Could not start purchase: " + safeMessage(exception)
            );
        }
    }

    private AuctionPurchaseResult executeLocked(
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
            return AuctionPurchaseResult.failure(
                    "Listing does not exist."
            );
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
                item.getType().name(),
                item.getAmount(),
                listing.price(),
                AuctionPurchaseStatus.PENDING,
                now,
                now
        );

        try {
            if (!history.insertIfAbsent(record)) {
                return history.findByRequestId(request.requestId())
                        .map(existing ->
                                existingRequestResult(existing, request))
                        .orElseGet(() ->
                                AuctionPurchaseResult.failure(
                                        "Could not create purchase record."
                                ));
            }
        } catch (Exception exception) {
            return AuctionPurchaseResult.failure(
                    "Could not save purchase record: "
                            + safeMessage(exception)
            );
        }

        /*
         * Exception from a gateway operation means its outcome is unknown.
         * In that case we do not compensate blindly. The listing remains
         * reserved if reservation may already have succeeded.
         */

        boolean reserved;

        try {
            reserved = gateway.reserveListing(
                    listing.listingId(),
                    request.buyerId(),
                    request.requestId()
            );
        } catch (Exception exception) {
            return markNeedsReview(
                    record,
                    "Listing reservation result is unknown: "
                            + safeMessage(exception)
            );
        }

        if (!reserved) {
            return finishKnownFailure(
                    record,
                    "Listing is no longer available."
            );
        }

        boolean buyerDebited;

        try {
            buyerDebited = gateway.debitBuyer(
                    request.buyerId(),
                    listing.price(),
                    request.requestId()
            );
        } catch (Exception exception) {
            return markNeedsReview(
                    record,
                    "Buyer payment result is unknown: "
                            + safeMessage(exception)
            );
        }

        if (!buyerDebited) {
            return compensateKnownOperations(
                    record, item, true,
                    false, false, false,
                    "Insufficient funds or payment failed."
            );
        }

        boolean itemDelivered;

        try {
            itemDelivered = gateway.deliverItem(
                    request.buyerId(),
                    item,
                    request.requestId()
            );
        } catch (Exception exception) {
            return markNeedsReview(
                    record,
                    "Item delivery result is unknown: "
                            + safeMessage(exception)
            );
        }

        if (!itemDelivered) {
            return compensateKnownOperations(
                    record, item, true,
                    true, false, false,
                    "Could not deliver the item."
            );
        }

        boolean sellerCredited;

        try {
            sellerCredited = gateway.creditSeller(
                    listing.sellerId(),
                    listing.price(),
                    request.requestId()
            );
        } catch (Exception exception) {
            return markNeedsReview(
                    record,
                    "Seller payment result is unknown: "
                            + safeMessage(exception)
            );
        }

        if (!sellerCredited) {
            return compensateKnownOperations(
                    record, item, true,
                    true, true, false,
                    "Could not pay the seller."
            );
        }

        boolean listingSold;

        try {
            listingSold = gateway.markListingSold(
                    listing.listingId(),
                    request.requestId()
            );
        } catch (Exception exception) {
            return markNeedsReview(
                    record,
                    "Listing completion result is unknown: "
                            + safeMessage(exception)
            );
        }

        if (!listingSold) {
            return compensateKnownOperations(
                    record, item, true,
                    true, true, true,
                    "Could not finalize the listing."
            );
        }

        AuctionPurchaseRecord completed = record.withStatus(
                AuctionPurchaseStatus.SUCCESS,
                System.currentTimeMillis()
        );

        try {
            if (!history.update(completed)) {
                return AuctionPurchaseResult.needsReview(
                        "Purchase completed, but history needs reconciliation.",
                        completed
                );
            }
        } catch (Exception exception) {
            return AuctionPurchaseResult.needsReview(
                    "Purchase completed, but history could not be saved: "
                            + safeMessage(exception),
                    completed
            );
        }

        return AuctionPurchaseResult.success(completed);
    }

    private AuctionPurchaseResult compensateKnownOperations(
            AuctionPurchaseRecord record,
            ItemStack item,
            boolean reserved,
            boolean buyerDebited,
            boolean itemDelivered,
            boolean sellerCredited,
            String reason
    ) {
        UUID transactionId = record.requestId();

        boolean sellerReversed = !sellerCredited;
        boolean itemReclaimed = !itemDelivered;
        boolean buyerRefunded = !buyerDebited;
        boolean listingReleased = !reserved;

        /*
         * Reverse seller payment first. Do not refund buyer if seller
         * payment cannot be reversed.
         */
        if (sellerCredited) {
            try {
                sellerReversed = gateway.withdrawSeller(
                        record.sellerId(),
                        record.price(),
                        transactionId
                );
            } catch (Exception ignored) {
                sellerReversed = false;
            }
        }

        /*
         * Reclaim the delivered item before refunding the buyer.
         */
        if (itemDelivered) {
            try {
                itemReclaimed = gateway.reclaimDeliveredItem(
                        record.buyerId(),
                        item,
                        transactionId
                );
            } catch (Exception ignored) {
                itemReclaimed = false;
            }
        }

        boolean canRefundBuyer =
                sellerReversed && itemReclaimed;

        if (buyerDebited && canRefundBuyer) {
            try {
                buyerRefunded = gateway.refundBuyer(
                        record.buyerId(),
                        record.price(),
                        transactionId
                );
            } catch (Exception ignored) {
                buyerRefunded = false;
            }
        } else if (buyerDebited) {
            buyerRefunded = false;
        }

        boolean allCompensated =
                sellerReversed
                        && itemReclaimed
                        && buyerRefunded;

        if (reserved && allCompensated) {
            try {
                listingReleased = gateway.releaseListing(
                        record.listingId(),
                        transactionId
                );
            } catch (Exception ignored) {
                listingReleased = false;
            }
        }

        allCompensated = allCompensated && listingReleased;

        if (!allCompensated) {
            return markNeedsReview(
                    record,
                    reason + " Compensation is incomplete."
            );
        }

        AuctionPurchaseStatus status = buyerDebited
                ? AuctionPurchaseStatus.REFUNDED
                : AuctionPurchaseStatus.FAILED;

        return persistStatus(
                record,
                status,
                reason
        );
    }

    private AuctionPurchaseResult finishKnownFailure(
            AuctionPurchaseRecord record,
            String message
    ) {
        return persistStatus(
                record,
                AuctionPurchaseStatus.FAILED,
                message
        );
    }

    private AuctionPurchaseResult markNeedsReview(
            AuctionPurchaseRecord record,
            String message
    ) {
        return persistStatus(
                record,
                AuctionPurchaseStatus.NEEDS_REVIEW,
                message
        );
    }

    private AuctionPurchaseResult persistStatus(
            AuctionPurchaseRecord original,
            AuctionPurchaseStatus status,
            String message
    ) {
        AuctionPurchaseRecord updated = original.withStatus(
                status,
                System.currentTimeMillis()
        );

        try {
            if (!history.update(updated)) {
                return AuctionPurchaseResult.needsReview(
                        message + " History update requires review.",
                        updated
                );
            }
        } catch (Exception exception) {
            return AuctionPurchaseResult.needsReview(
                    message + " History update failed: "
                            + safeMessage(exception),
                    updated
            );
        }

        return new AuctionPurchaseResult(
                status,
                message,
                updated
        );
    }

    private static AuctionPurchaseResult existingRequestResult(
            AuctionPurchaseRecord existing,
            AuctionPurchaseRequest request
    ) {
        if (!existing.matches(request)) {
            return AuctionPurchaseResult.failure(
                    "Request ID has already been used."
            );
        }

        return switch (existing.status()) {
            case SUCCESS ->
                    AuctionPurchaseResult.success(existing);

            case PENDING ->
                    AuctionPurchaseResult.pending(
                            "Purchase is awaiting reconciliation.",
                            existing
                    );

            case NEEDS_REVIEW ->
                    AuctionPurchaseResult.needsReview(
                            "Purchase requires manual reconciliation.",
                            existing
                    );

            case FAILED, REFUNDED ->
                    new AuctionPurchaseResult(
                            existing.status(),
                            "This purchase was already processed.",
                            existing
                    );
        };
    }

    private static String safeMessage(Exception exception) {
        String message = exception.getMessage();

        return message == null || message.isBlank()
                ? exception.getClass().getSimpleName()
                : message;
    }
        }
