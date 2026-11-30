package vn.phuc.pscore.shop;

import vn.phuc.pscore.economy.Money;

import java.util.Objects;

public final class ShopPricingPolicy {

    private static final long PRICE_PERCENT = 110L;
    private static final long BASE_PERCENT = 100L;

    /**
     * Giá shop bằng 110% giá bán lại.
     * Kết quả được làm tròn lên đến đơn vị tiền nguyên.
     */
    public Money calculateBuyPrice(Money sellPrice) {
        Objects.requireNonNull(sellPrice);

        long base = sellPrice.getAmount();

        if (base == 0) {
            return Money.ZERO;
        }

        long multiplied = Math.multiplyExact(
                base,
                PRICE_PERCENT
        );

        long roundedUp = Math.addExact(
                multiplied,
                BASE_PERCENT - 1
        ) / BASE_PERCENT;

        return Money.of(roundedUp);
    }
}
