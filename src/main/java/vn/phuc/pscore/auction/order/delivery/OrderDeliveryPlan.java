package vn.phuc.pscore.auction.order.delivery;

public final class OrderDeliveryPlan {

    private final boolean matches;
    private final int offeredAmount;
    private final int acceptedAmount;
    private final int surplusAmount;
    private final String reason;

    public OrderDeliveryPlan(
            boolean matches,
            int offeredAmount,
            int acceptedAmount,
            int surplusAmount,
            String reason
    ) {
        if (offeredAmount <= 0
                || acceptedAmount < 0
                || surplusAmount < 0
                || (long) acceptedAmount + surplusAmount != offeredAmount) {
            throw new IllegalArgumentException(
                    "Invalid delivery plan quantities."
            );
        }

        if (matches && acceptedAmount == 0) {
            throw new IllegalArgumentException(
                    "A matching plan must accept at least one item."
            );
        }

        this.matches = matches;
        this.offeredAmount = offeredAmount;
        this.acceptedAmount = acceptedAmount;
        this.surplusAmount = surplusAmount;
        this.reason = reason == null ? "" : reason;
    }

    public boolean matches() {
        return matches;
    }

    public int getOfferedAmount() {
        return offeredAmount;
    }

    public int getAcceptedAmount() {
        return acceptedAmount;
    }

    public int getSurplusAmount() {
        return surplusAmount;
    }

    public String getReason() {
        return reason;
    }
}
