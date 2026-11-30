package vn.phuc.pscore.auction.order.delivery;

import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public final class OrderDeliveryService {

    private final OrderDeliveryRepository repository;
    private final OrderDeliveryMatcher matcher;

    public OrderDeliveryService(
            OrderDeliveryRepository repository,
            OrderDeliveryMatcher matcher
    ) {
        this.repository = Objects.requireNonNull(
                repository,
                "repository"
        );
        this.matcher = Objects.requireNonNull(
                matcher,
                "matcher"
        );
    }

    public OrderDeliveryRecord prepare(
            OrderDeliveryRequest request
    ) {
        Objects.requireNonNull(request, "request");

        ItemStack offered = request.getOfferedItem();

        OrderDeliveryPlan plan = matcher.createPlan(
                request.getRequirement(),
                offered,
                request.getRemainingQuantity()
        );

        OrderDeliveryStatus status = plan.matches()
                ? OrderDeliveryStatus.PREPARED
                : OrderDeliveryStatus.REJECTED;

        OrderDeliveryRecord record = new OrderDeliveryRecord(
                UUID.randomUUID(),
                request.getOrderId(),
                request.getSupplierUuid(),
                offered.serializeAsBytes(),
                plan.getOfferedAmount(),
                plan.getAcceptedAmount(),
                plan.getSurplusAmount(),
                status,
                request.getCreatedAt(),
                request.getCreatedAt()
        );

        repository.save(record);
        return record;
    }

    public Optional<OrderDeliveryRecord> find(UUID deliveryId) {
        return repository.findById(
                Objects.requireNonNull(deliveryId, "deliveryId")
        );
    }

    public List<OrderDeliveryRecord> getOrderHistory(UUID orderId) {
        return repository.findByOrder(
                Objects.requireNonNull(orderId, "orderId")
        );
    }

    public boolean complete(UUID deliveryId, long now) {
        return transition(
                deliveryId,
                OrderDeliveryStatus.PREPARED,
                OrderDeliveryStatus.COMPLETED,
                now
        );
    }

    public boolean cancel(UUID deliveryId, long now) {
        return transition(
                deliveryId,
                OrderDeliveryStatus.PREPARED,
                OrderDeliveryStatus.CANCELLED,
                now
        );
    }

    public boolean requireReview(UUID deliveryId, long now) {
        return transition(
                deliveryId,
                OrderDeliveryStatus.PREPARED,
                OrderDeliveryStatus.NEEDS_REVIEW,
                now
        );
    }

    private boolean transition(
            UUID deliveryId,
            OrderDeliveryStatus expected,
            OrderDeliveryStatus target,
            long now
    ) {
        Objects.requireNonNull(deliveryId, "deliveryId");

        if (now < 0) {
            throw new IllegalArgumentException(
                    "Invalid delivery timestamp."
            );
        }

        return repository.updateStatus(
                deliveryId,
                expected,
                target,
                now
        );
    }
}
