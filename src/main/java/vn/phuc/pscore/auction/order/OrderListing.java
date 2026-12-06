package vn.phuc.pscore.auction.order;

import vn.phuc.pscore.auction.order.delivery.OrderItemRequirement;
import vn.phuc.pscore.economy.Money;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public final class OrderListing {

    private final UUID orderId;
    private final UUID ownerUuid;
    private final String materialKey;
    private final OrderCategory category;
    private final int requestedQuantity;
    private final int remainingQuantity;
    private final int deliveredQuantity;
    private final Money unitPrice;
    private final Map<String, Integer> requiredEnchantments;
    private final OrderStatus status;
    private final long createdAt;
    private final long expiresAt;
    private final long updatedAt;

    /**
     * Constructor tương thích với các điểm gọi cũ.
     */
    public OrderListing(
            UUID orderId,
            UUID ownerUuid,
            String materialKey,
            OrderCategory category,
            int requestedQuantity,
            int remainingQuantity,
            int deliveredQuantity,
            Money unitPrice,
            OrderStatus status,
            long createdAt,
            long expiresAt,
            long updatedAt
    ) {
        this(
                orderId,
                ownerUuid,
                materialKey,
                category,
                requestedQuantity,
                remainingQuantity,
                deliveredQuantity,
                unitPrice,
                Map.of(),
                status,
                createdAt,
                expiresAt,
                updatedAt
        );
    }

    public OrderListing(
            UUID orderId,
            UUID ownerUuid,
            String materialKey,
            OrderCategory category,
            int requestedQuantity,
            int remainingQuantity,
            int deliveredQuantity,
            Money unitPrice,
            Map<String, Integer> requiredEnchantments,
            OrderStatus status,
            long createdAt,
            long expiresAt,
            long updatedAt
    ) {
        this.orderId = Objects.requireNonNull(
                orderId,
                "orderId"
        );

        this.ownerUuid = Objects.requireNonNull(
                ownerUuid,
                "ownerUuid"
        );

        this.category = Objects.requireNonNull(
                category,
                "category"
        );

        this.unitPrice = Objects.requireNonNull(
                unitPrice,
                "unitPrice"
        );

        this.status = Objects.requireNonNull(
                status,
                "status"
        );

        OrderItemRequirement requirement =
                new OrderItemRequirement(
                        materialKey,
                        requiredEnchantments
                );

        if (requestedQuantity <= 0
                || remainingQuantity < 0
                || deliveredQuantity < 0
                || (long) remainingQuantity + deliveredQuantity
                        != requestedQuantity) {
            throw new IllegalArgumentException(
                    "Invalid order quantities."
            );
        }

        if (unitPrice.isZero()) {
            throw new IllegalArgumentException(
                    "Unit price must be positive."
            );
        }

        Math.multiplyExact(
                (long) requestedQuantity,
                unitPrice.getAmount()
        );

        if (createdAt < 0
                || expiresAt <= createdAt
                || updatedAt < createdAt) {
            throw new IllegalArgumentException(
                    "Invalid order timestamps."
            );
        }

        if (status == OrderStatus.COMPLETED
                && remainingQuantity != 0) {
            throw new IllegalArgumentException(
                    "Completed order cannot have remaining quantity."
            );
        }

        if (status == OrderStatus.ACTIVE
                && remainingQuantity == 0) {
            throw new IllegalArgumentException(
                    "Active order must have remaining quantity."
            );
        }

        this.materialKey = requirement.getMaterialKey();
        this.requiredEnchantments =
                requirement.getRequiredEnchantments();

        this.requestedQuantity = requestedQuantity;
        this.remainingQuantity = remainingQuantity;
        this.deliveredQuantity = deliveredQuantity;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
        this.updatedAt = updatedAt;
    }

    public OrderListing withProgress(
            int newRemainingQuantity,
            int newDeliveredQuantity,
            OrderStatus newStatus,
            long timestamp
    ) {
        return new OrderListing(
                orderId,
                ownerUuid,
                materialKey,
                category,
                requestedQuantity,
                newRemainingQuantity,
                newDeliveredQuantity,
                unitPrice,
                requiredEnchantments,
                newStatus,
                createdAt,
                expiresAt,
                timestamp
        );
    }

    public OrderListing withStatus(
            OrderStatus newStatus,
            long timestamp
    ) {
        return withProgress(
                remainingQuantity,
                deliveredQuantity,
                newStatus,
                timestamp
        );
    }

    public UUID getOrderId() {
        return orderId;
    }

    public UUID getOwnerUuid() {
        return ownerUuid;
    }

    public String getMaterialKey() {
        return materialKey;
    }

    public OrderCategory getCategory() {
        return category;
    }

    public int getRequestedQuantity() {
        return requestedQuantity;
    }

    public int getRemainingQuantity() {
        return remainingQuantity;
    }

    public int getDeliveredQuantity() {
        return deliveredQuantity;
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

    public OrderStatus getStatus() {
        return status;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public long getExpiresAt() {
        return expiresAt;
    }

    public long getUpdatedAt() {
        return updatedAt;
    }

    public boolean isActive() {
        return status == OrderStatus.ACTIVE;
    }
    }
