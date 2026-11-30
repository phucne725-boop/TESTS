package vn.phuc.pscore.auction.order;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public final class OrderService {

    public static final long ORDER_LIFETIME_MILLIS =
            2L * 24 * 60 * 60 * 1000;

    private final OrderRepository repository;
    private final int pageSize;

    public OrderService(
            OrderRepository repository,
            int pageSize
    ) {
        this.repository = Objects.requireNonNull(
                repository,
                "repository"
        );

        if (pageSize <= 0) {
            throw new IllegalArgumentException(
                    "Page size must be positive."
            );
        }

        this.pageSize = pageSize;
    }

    public OrderListing create(
            OrderCreateRequest request,
            long now
    ) {
        Objects.requireNonNull(request, "request");

        if (now < 0) {
            throw new IllegalArgumentException(
                    "Invalid creation timestamp."
            );
        }

        long expiresAt = Math.addExact(
                now,
                ORDER_LIFETIME_MILLIS
        );

        OrderListing order = new OrderListing(
                UUID.randomUUID(),
                request.getOwnerUuid(),
                request.getMaterialKey(),
                request.getCategory(),
                request.getQuantity(),
                request.getQuantity(),
                0,
                request.getUnitPrice(),
                OrderStatus.ACTIVE,
                now,
                expiresAt,
                now
        );

        repository.save(order);
        return order;
    }

    public OrderPage getPage(
            OrderFilter filter,
            int page
    ) {
        Objects.requireNonNull(filter, "filter");

        if (page < 0) {
            throw new IllegalArgumentException(
                    "Page cannot be negative."
            );
        }

        long offsetLong = (long) page * pageSize;
        int total = repository.countActive(filter);

        if (offsetLong > Integer.MAX_VALUE) {
            return new OrderPage(
                    List.of(),
                    page,
                    pageSize,
                    total
            );
        }

        List<OrderListing> orders = repository.findActive(
                filter,
                (int) offsetLong,
                pageSize
        );

        return new OrderPage(
                orders,
                page,
                pageSize,
                total
        );
    }

    public Optional<OrderListing> find(UUID orderId) {
        return repository.findById(
                Objects.requireNonNull(orderId)
        );
    }

    public boolean close(
            UUID ownerUuid,
            UUID orderId,
            long now
    ) {
        OrderListing order = repository.findById(orderId)
                .orElse(null);

        if (order == null
                || !order.getOwnerUuid().equals(ownerUuid)
                || !order.isActive()) {
            return false;
        }

        return repository.updateStatus(
                orderId,
                OrderStatus.ACTIVE,
                OrderStatus.CLOSED,
                now
        );
    }

    public Optional<OrderListing> recordDelivery(
            UUID orderId,
            int amount,
            long now
    ) {
        OrderListing current = repository.findById(orderId)
                .orElse(null);

        if (current == null
                || !current.isActive()
                || amount <= 0
                || amount > current.getRemainingQuantity()
                || now >= current.getExpiresAt()) {
            return Optional.empty();
        }

        boolean updated = repository.updateProgress(
                orderId,
                current.getRemainingQuantity(),
                amount,
                now
        );

        if (!updated) {
            return Optional.empty();
        }

        return repository.findById(orderId);
    }

    public int expireDueOrders(long now) {
        if (now < 0) {
            throw new IllegalArgumentException(
                    "Invalid current timestamp."
            );
        }

        return repository.expireDue(now);
    }

    public int countActiveByOwner(UUID ownerUuid) {
        return repository.countActiveByOwner(ownerUuid);
    }

    public int getPageSize() {
        return pageSize;
    }
}
