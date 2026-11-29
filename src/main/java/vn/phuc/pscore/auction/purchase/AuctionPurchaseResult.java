package vn.phuc.pscore.auction.purchase;

import java.util.Objects;

public record AuctionPurchaseResult(
        AuctionPurchaseStatus status,
        String message,
        AuctionPurchaseRecord record
) {
    public AuctionPurchaseResult {
        Objects.requireNonNull(status, "status");
        message = Objects.requireNonNullElse(message, "");
    }

    public boolean successful() {
        return status == AuctionPurchaseStatus.SUCCESS;
    }

    public boolean pending() {
        return status == AuctionPurchaseStatus.PENDING
                || status == AuctionPurchaseStatus.NEEDS_REVIEW;
    }

    public static AuctionPurchaseResult success(
            AuctionPurchaseRecord record
    ) {
        return new AuctionPurchaseResult(
                AuctionPurchaseStatus.SUCCESS,
                "Purchase completed.",
                Objects.requireNonNull(record, "record")
        );
    }

    public static AuctionPurchaseResult failure(String message) {
        return new AuctionPurchaseResult(
                AuctionPurchaseStatus.FAILED,
                message,
                null
        );
    }

    public static AuctionPurchaseResult pending(
            String message,
            AuctionPurchaseRecord record
    ) {
        return new AuctionPurchaseResult(
                AuctionPurchaseStatus.PENDING,
                message,
                record
        );
    }

    public static AuctionPurchaseResult needsReview(
            String message,
            AuctionPurchaseRecord record
    ) {
        return new AuctionPurchaseResult(
                AuctionPurchaseStatus.NEEDS_REVIEW,
                message,
                record
        );
    }
}
