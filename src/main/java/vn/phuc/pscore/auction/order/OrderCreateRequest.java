package vn.phuc.pscore.auction.order;

import vn.phuc.pscore.economy.Money;

import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

public final class OrderCreateRequest {

    private final UUID ownerUuid;
    private final String materialKey;
    private final int quantity;
    private final Money unitPrice;

    public OrderCreateRequest(
            UUID ownerUuid,
            String materialKey,
            int quantity,
            Money unitPrice
    ) {
        this.ownerUuid = Objects.requireNonNull(ownerUuid, "ownerUuid");

        if (materialKey == null || materialKey.isBlank()) {
            throw new IllegalArgumentException("Material key is required.");
        }

        if (quantity <= 0) {
            throw new IllegalArgumentException("Quantity must be positive.");
        }

        this.materialKey = materialKey.trim().toLowerCase(Locale.ROOT);
        this.quantity = quantity;
        this.unitPrice = Objects.requireNonNull(unitPrice, "unitPrice");

        if (unitPrice.isZero()) {
            throw new IllegalArgumentException("Unit price must be positive.");
        }

        Math.multiplyExact((long) quantity, unitPrice.getAmount());
    }

    public UUID getOwnerUuid() { return ownerUuid; }
    public String getMaterialKey() { return materialKey; }
    public int getQuantity() { return quantity; }
    public Money getUnitPrice() { return unitPrice; }

    public OrderCategory getCategory() {
        return OrderCategory.classify(materialKey);
    }

    public long getTotalValue() {
        return Math.multiplyExact(
                (long) quantity,
                unitPrice.getAmount()
        );
    }
}
