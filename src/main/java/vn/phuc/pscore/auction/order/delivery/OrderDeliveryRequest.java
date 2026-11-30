package vn.phuc.pscore.auction.order.delivery;

import org.bukkit.inventory.ItemStack;

import java.util.Objects;
import java.util.UUID;

public final class OrderDeliveryRequest {

    private final UUID orderId;
    private final UUID supplierUuid;
    private final OrderItemRequirement requirement;
    private final ItemStack offeredItem;
    private final int remainingQuantity;
    private final long createdAt;

    public OrderDeliveryRequest(
            UUID orderId,
            UUID supplierUuid,
            OrderItemRequirement requirement,
            ItemStack offeredItem,
            int remainingQuantity,
            long createdAt
    ) {
        this.orderId = Objects.requireNonNull(orderId, "orderId");
        this.supplierUuid = Objects.requireNonNull(
                supplierUuid,
                "supplierUuid"
        );
        this.requirement = Objects.requireNonNull(
                requirement,
                "requirement"
        );

        if (offeredItem == null || offeredItem.getType().isAir()) {
            throw new IllegalArgumentException("Invalid offered item.");
        }

        if (remainingQuantity <= 0 || createdAt < 0) {
            throw new IllegalArgumentException(
                    "Invalid delivery request values."
            );
        }

        this.offeredItem = offeredItem.clone();
        this.remainingQuantity = remainingQuantity;
        this.createdAt = createdAt;
    }

    public UUID getOrderId() {
        return orderId;
    }

    public UUID getSupplierUuid() {
        return supplierUuid;
    }

    public OrderItemRequirement getRequirement() {
        return requirement;
    }

    public ItemStack getOfferedItem() {
        return offeredItem.clone();
    }

    public int getRemainingQuantity() {
        return remainingQuantity;
    }

    public long getCreatedAt() {
        return createdAt;
    }
}
