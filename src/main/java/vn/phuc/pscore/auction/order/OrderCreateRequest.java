package vn.phuc.pscore.auction.order;

import vn.phuc.pscore.auction.order.delivery.OrderItemRequirement;
import vn.phuc.pscore.economy.Money;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public final class OrderCreateRequest {

    private final UUID ownerUuid;
    private final String materialKey;
    private final int quantity;
    private final Money unitPrice;
    private final Map<String, Integer> requiredEnchantments;

    public OrderCreateRequest(
            UUID ownerUuid,
            String materialKey,
            int quantity,
            Money unitPrice
    ) {
        this(
                ownerUuid,
                materialKey,
                quantity,
                unitPrice,
                Map.of()
        );
    }

    public OrderCreateRequest(
            UUID ownerUuid,
            String materialKey,
            int quantity,
            Money unitPrice,
            Map<String, Integer> requiredEnchantments
    ) {
        this.ownerUuid = Objects.requireNonNull(
                ownerUuid,
                "ownerUuid"
        );

        if (quantity <= 0) {
            throw new IllegalArgumentException(
                    "Quantity must be positive."
            );
        }

        this.unitPrice = Objects.requireNonNull(
                unitPrice,
                "unitPrice"
        );

        if (unitPrice.isZero()) {
            throw new IllegalArgumentException(
                    "Unit price must be positive."
            );
        }

        Math.multiplyExact(
                (long) quantity,
                unitPrice.getAmount()
        );

        OrderItemRequirement requirement =
                new OrderItemRequirement(
                        materialKey,
                        requiredEnchantments
                );

        this.materialKey = requirement.getMaterialKey();
        this.requiredEnchantments =
                requirement.getRequiredEnchantments();

        this.quantity = quantity;
    }

    public UUID getOwnerUuid() {
        return ownerUuid;
    }

    public String getMaterialKey() {
        return materialKey;
    }

    public int getQuantity() {
        return quantity;
    }

    public Money getUnitPrice() {
        return unitPrice;
    }

    public Map<String, Integer> getRequiredEnchantments() {
        return requiredEnchantments;
    }

    public OrderItemRequirement getRequirement() {
        return new OrderItemRequirement(
                materialKey,
                requiredEnchantments
        );
    }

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
