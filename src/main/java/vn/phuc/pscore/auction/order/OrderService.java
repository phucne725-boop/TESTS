package vn.phuc.pscore.auction.order;

import vn.phuc.pscore.auction.order.delivery.OrderDeliveryRecord;
import vn.phuc.pscore.auction.order.delivery.OrderDeliveryStage;
import vn.phuc.pscore.auction.order.delivery.OrderDeliveryStatus;
import vn.phuc.pscore.role.RoleLimitService;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public final class OrderService {

    public static final long ORDER_LIFETIME_MILLIS =
            2L * 24 * 60 * 60 * 1000;
    public static final int NORMAL_ACTIVE_ORDER_LIMIT = 10;

    private final OrderRepository repository;
    private final int pageSize;
    private final RoleLimitService roleLimits;

    public OrderService(
            OrderRepository repository,
            int pageSize
    ) {
        this(repository, pageSize, null);
    }

    public OrderService(
            OrderRepository repository,
            int pageSize,
            RoleLimitService roleLimits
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
        this.roleLimits = roleLimits;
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

        int limit = roleLimits == null
                ? NORMAL_ACTIVE_ORDER_LIMIT
                : roleLimits.getOrderLimit(request.getOwnerUuid());
        int currentCount = repository.countActiveByOwner(request.getOwnerUuid());
        if (currentCount >= limit) {
            throw new IllegalStateException(
                    "Bạn đã đạt giới hạn " + limit
                            + " đơn mua đang hoạt động của rank hiện tại."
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
                request.getRequiredEnchantments(),
                OrderStatus.ACTIVE,
                now,
                expiresAt,
                now
        );

        repository.saveWithEscrow(
                order,
                request.getTotalValue()
        );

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
                Objects.requireNonNull(
                        orderId,
                        "orderId"
                )
        );
    }

    public List<OrderListing> findByOwner(UUID ownerUuid) {
        return repository.findByOwner(
                Objects.requireNonNull(
                        ownerUuid,
                        "ownerUuid"
                )
        );
    }

    public boolean close(
            UUID ownerUuid,
            UUID orderId,
            long now
    ) {
        Objects.requireNonNull(ownerUuid, "ownerUuid");
        Objects.requireNonNull(orderId, "orderId");

        if (now < 0) {
            throw new IllegalArgumentException(
                    "Invalid close timestamp."
            );
        }

        return repository.closeWithRefund(
                ownerUuid,
                orderId,
                now
        );
    }

    /**
     * Quyết toán giao hàng bằng transaction của OrderRepository.
     * Việc cập nhật Order, escrow, số dư, transaction journal,
     * delivery và History phải hoàn tất cùng nhau.
     */
    public boolean settleDelivery(
            OrderDeliveryRecord delivery,
            long now
    ) {
        Objects.requireNonNull(delivery, "delivery");

        if (now < 0) {
            throw new IllegalArgumentException(
                    "Invalid delivery timestamp."
            );
        }

        if (delivery.getStage() == OrderDeliveryStage.SETTLED) {
            return delivery.getStatus()
                    == OrderDeliveryStatus.COMPLETED;
        }

        if (delivery.getStage()
                != OrderDeliveryStage.ITEM_REMOVED) {
            return false;
        }

        return repository.settleDelivery(
                delivery,
                now
        );
    }

    /**
     * API cũ giữ lại để tương thích.
     * Không dùng API này cho quy trình giao mới.
     */
    @Deprecated
    public Optional<OrderListing> recordDelivery(
            UUID orderId,
            int amount,
            long now
    ) {
        Objects.requireNonNull(orderId, "orderId");

        if (amount <= 0 || now < 0) {
            throw new IllegalArgumentException(
                    "Invalid delivery request."
            );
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
                Objects.requireNonNull(
                        ownerUuid,
                        "ownerUuid"
                )
        );
    }

    public int getPageSize() {
        return pageSize;
    }
}
