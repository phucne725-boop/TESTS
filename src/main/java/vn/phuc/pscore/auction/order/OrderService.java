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

    public OrderService(OrderRepository repository, int pageSize) {
        this.repository = Objects.requireNonNull(repository, "repository");

        if (pageSize <= 0) {
            throw new IllegalArgumentException(
                    "Page size must be positive."
            );
        }

        this.pageSize = pageSize;
    }

    public OrderListing create(OrderCreateRequest request, long now) {
        Objects.requireNonNull(request, "request");

        if (now < 0) {
            throw new IllegalArgumentException(
                    "Invalid creation timestamp."
            );
        }

        long expiresAt = Math.addExact(now, ORDER_LIFETIME_MILLIS);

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

        // Trừ toàn bộ tiền và tạo Order + escrow trong cùng SQLite transaction.
        repository.saveWithEscrow(order, request.getTotalValue());
        return order;
    }

    public OrderPage getPage(OrderFilter filter, int page) {
        Objects.requireNonNull(filter, "filter");

        if (page < 0) {
            throw new IllegalArgumentException("Page cannot be negative.");
        }

        long offsetLong = (long) page * pageSize;
        int total = repository.countActive(filter);

        if (offsetLong > Integer.MAX_VALUE) {
            return new OrderPage(List.of(), page, pageSize, total);
        }

        List<OrderListing> orders = repository.findActive(
                filter,
                (int) offsetLong,
                pageSize
        );

        return new OrderPage(orders, page, pageSize, total);
    }

    public Optional<OrderListing> find(UUID orderId) {
        return repository.findById(
                Objects.requireNonNull(orderId, "orderId")
        );
    }

    public boolean close(UUID ownerUuid, UUID orderId, long now) {
        Objects.requireNonNull(ownerUuid, "ownerUuid");
        Objects.requireNonNull(orderId, "orderId");

        if (now < 0) {
            throw new IllegalArgumentException("Invalid close timestamp.");
        }

        // Kiểm tra quyền sở hữu và đổi trạng thái + hoàn escrow nguyên tử.
        return repository.closeWithRefund(ownerUuid, orderId, now);
    }

    /**
     * Chưa cho phép ghi nhận giao hàng ở giai đoạn này.
     *
     * Việc cập nhật số lượng đơn và trả tiền phải được thực hiện cùng
     * quy trình giữ vật phẩm có khả năng phục hồi sau crash.
     */
    public Optional<OrderListing> recordDelivery(
            UUID orderId,
            int amount,
            long now
    ) {
        Objects.requireNonNull(orderId, "orderId");

        if (amount <= 0 || now < 0) {
            throw new IllegalArgumentException("Invalid delivery request.");
        }

        return Optional.empty();
    }

    public int expireDueOrders(long now) {
        if (now < 0) {
            throw new IllegalArgumentException(
                    "Invalid current timestamp."
            );
        }

        return repository.expireDueWithRefund(now);
    }

    public int countActiveByOwner(UUID ownerUuid) {
        return repository.countActiveByOwner(
                Objects.requireNonNull(ownerUuid, "ownerUuid")
        );
    }

    public int getPageSize() {
        return pageSize;
    }
}
