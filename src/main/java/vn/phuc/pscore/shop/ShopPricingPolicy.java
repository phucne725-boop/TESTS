package vn.phuc.pscore.shop;

import vn.phuc.pscore.economy.Money;

import java.util.Objects;

/** Shop purchase price is 110% of the configured sell price, rounded up. */
public final class ShopPricingPolicy {

    private static final long BUY_PERCENT = 110L;
    private static final long BASE_PERCENT = 100L;

    public Money calculateBuyPrice(Money sellPrice) {
        Objects.requireNonNull(sellPrice, "sellPrice");

        long base = sellPrice.getAmount();

        if (base < 0) {
            throw new IllegalArgumentException(
                    "Sell price cannot be negative."
            );
        }

        if (base == 0) {
            return Money.ZERO;
        }

        long numerator = Math.multiplyExact(
                base,
                BUY_PERCENT
        );

        long roundedUp = Math.addExact(
                numerator,
                BASE_PERCENT - 1
        ) / BASE_PERCENT;

        return Money.of(roundedUp);
    }
}
