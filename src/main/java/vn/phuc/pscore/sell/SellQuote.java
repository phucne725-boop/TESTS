package vn.phuc.pscore.sell;

import vn.phuc.pscore.economy.Money;

import java.util.List;
import java.util.Objects;

public final class SellQuote {

    private final List<SellQuoteLine> lines;
    private final Money totalPrice;
    private final long createdAt;

    public SellQuote(List<SellQuoteLine> lines) {
        Objects.requireNonNull(lines);

        if (lines.isEmpty()) {
            throw new IllegalArgumentException(
                    "A sell quote must contain at least one item."
            );
        }

        this.lines = List.copyOf(lines);

        long total = 0L;
        for (SellQuoteLine line : this.lines) {
            total = Math.addExact(
                    total,
                    line.getTotalPrice().getAmount()
            );
        }

        this.totalPrice = Money.of(total);
        this.createdAt = System.currentTimeMillis();
    }

    public List<SellQuoteLine> getLines() {
        return lines;
    }

    public Money getTotalPrice() {
        return totalPrice;
    }

    public long getCreatedAt() {
        return createdAt;
    }
}
