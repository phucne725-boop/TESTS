package vn.phuc.pscore.auction.order.delivery;

import org.bukkit.inventory.ItemStack;
import vn.phuc.pscore.auction.order.OrderService;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public final class OrderDeliveryService {

    private final OrderDeliveryRepository repository;
    private final OrderDeliveryMatcher matcher;
    private final OrderService orderService;

    public OrderDeliveryService(
            OrderDeliveryRepository repository,
            OrderDeliveryMatcher matcher,
            OrderService orderService
    ) {
        this.repository = Objects.requireNonNull(
                repository,
                "repository"
        );

        this.matcher = Objects.requireNonNull(
                matcher,
                "matcher"
        );

        this.orderService = Objects.requireNonNull(
                orderService,
                "orderService"
        );
    }

    public OrderDeliveryRecord prepare(
            OrderDeliveryRequest request
    ) {
        Objects.requireNonNull(request, "request");

        ItemStack offered = request.getOfferedItem();

        if (offered == null || offered.getType().isAir()) {
            throw new IllegalArgumentException(
                    "Invalid offered item."
            );
        }

        OrderDeliveryPlan plan = matcher.createPlan(
                request.getRequirement(),
                offered,
                request.getRemainingQuantity()
        );

        if (!plan.matches() || plan.getAcceptedAmount() <= 0) {
            throw new IllegalArgumentException(
                    plan.getReason().isBlank()
                            ? "Item does not match this order."
                            : plan.getReason()
            );
        }

        return savePrepared(
                request.getOrderId(),
                request.getSupplierUuid(),
                offered,
                plan.getOfferedAmount(),
                plan.getAcceptedAmount(),
                request.getCreatedAt()
        );
    }

    /**
     * Dùng cho giao vật phẩm trong Shulker.
     * recoveryItem phải là toàn bộ Shulker gốc trước khi thay đổi.
     */
    public OrderDeliveryRecord prepareCustom(
            UUID orderId,
            UUID supplierUuid,
            ItemStack recoveryItem,
            int offeredAmount,
            int acceptedAmount,
            long now
    ) {
        Objects.requireNonNull(orderId, "orderId");
        Objects.requireNonNull(supplierUuid, "supplierUuid");

        if (recoveryItem == null
                || recoveryItem.getType().isAir()
                || offeredAmount <= 0
                || acceptedAmount <= 0
                || acceptedAmount > offeredAmount
                || now < 0) {
            throw new IllegalArgumentException(
                    "Invalid custom delivery data."
            );
        }

        return savePrepared(
                orderId,
                supplierUuid,
                recoveryItem,
                offeredAmount,
                acceptedAmount,
                now
        );
    }

    private OrderDeliveryRecord savePrepared(
            UUID orderId,
            UUID supplierUuid,
            ItemStack recoveryItem,
            int offeredAmount,
            int acceptedAmount,
            long now
    ) {
        Objects.requireNonNull(orderId, "orderId");
        Objects.requireNonNull(supplierUuid, "supplierUuid");

        if (recoveryItem == null
                || recoveryItem.getType().isAir()
                || now < 0
                || offeredAmount <= 0
                || acceptedAmount <= 0
                || acceptedAmount > offeredAmount) {
            throw new IllegalArgumentException(
                    "Invalid delivery quantities or timestamp."
            );
        }

        OrderDeliveryRecord record = new OrderDeliveryRecord(
                UUID.randomUUID(),
                orderId,
                supplierUuid,
                recoveryItem.serializeAsBytes(),
                offeredAmount,
                acceptedAmount,
                offeredAmount - acceptedAmount,
                OrderDeliveryStatus.PREPARED,
                OrderDeliveryStage.PREPARED,
                "",
                now,
                now
        );

        repository.save(record);
        return record;
    }

    public Optional<OrderDeliveryRecord> find(UUID deliveryId) {
        return repository.findById(
                Objects.requireNonNull(
                        deliveryId,
                        "deliveryId"
                )
        );
    }

    public List<OrderDeliveryRecord> getOrderHistory(UUID orderId) {
        return repository.findByOrder(
                Objects.requireNonNull(
                        orderId,
                        "orderId"
                )
        );
    }

    public boolean markRemovalStarted(
            UUID deliveryId,
            long now
    ) {
        return transition(
                deliveryId,
                OrderDeliveryStage.PREPARED,
                OrderDeliveryStage.ITEM_REMOVAL_STARTED,
                OrderDeliveryStatus.PREPARED,
                "",
                now
        );
    }

    public boolean markItemRemoved(
            UUID deliveryId,
            long now
    ) {
        return transition(
                deliveryId,
                OrderDeliveryStage.ITEM_REMOVAL_STARTED,
                OrderDeliveryStage.ITEM_REMOVED,
                OrderDeliveryStatus.PREPARED,
                "",
                now
        );
    }

    public boolean complete(
            UUID deliveryId,
            long now
    ) {
        Objects.requireNonNull(deliveryId, "deliveryId");

        if (now < 0) {
            throw new IllegalArgumentException(
                    "Invalid delivery timestamp."
            );
        }

        OrderDeliveryRecord record = repository.findById(
                deliveryId
        ).orElse(null);

        if (record == null) {
            return false;
        }

        if (record.getStage() == OrderDeliveryStage.SETTLED) {
            return record.getStatus()
                    == OrderDeliveryStatus.COMPLETED;
        }

        if (record.getStage() != OrderDeliveryStage.ITEM_REMOVED) {
            return false;
        }

        return orderService.settleDelivery(
                record,
                now
        );
    }

    public boolean cancel(
            UUID deliveryId,
            long now
    ) {
        return transition(
                deliveryId,
                OrderDeliveryStage.PREPARED,
                OrderDeliveryStage.SETTLED,
                OrderDeliveryStatus.CANCELLED,
                "",
                now
        );
    }

    public boolean requireReview(
            UUID deliveryId,
            OrderDeliveryStage expectedStage,
            String reason,
            long now
    ) {
        if (expectedStage == null
                || !expectedStage.isRecoverable()) {
            return false;
        }

        return transition(
                deliveryId,
                expectedStage,
                OrderDeliveryStage.NEEDS_REVIEW,
                OrderDeliveryStatus.NEEDS_REVIEW,
                reason,
                now
        );
    }

    /**
     * Chính sách khôi phục:
     *
     * PREPARED:
     *   Chưa bắt đầu lấy item, hủy được an toàn.
     *
     * ITEM_REMOVAL_STARTED:
     *   Không thể biết item đã bị lấy hay chưa, chuyển NEEDS_REVIEW.
     *
     * ITEM_REMOVED:
     *   Cũng chuyển NEEDS_REVIEW sau restart. Không tự trả tiền vì
     *   controller có thể đã khôi phục stack vào túi trước khi server dừng.
     *
     * Giao dịch bình thường vẫn quyết toán ngay trong complete().
     */
    public void recoverPending() {
        for (OrderDeliveryRecord record : repository.findRecoverable()) {
            try {
                long now = System.currentTimeMillis();

                switch (record.getStage()) {
                    case PREPARED -> cancel(
                            record.getDeliveryId(),
                            now
                    );

                    case ITEM_REMOVAL_STARTED -> requireReview(
                            record.getDeliveryId(),
                            OrderDeliveryStage.ITEM_REMOVAL_STARTED,
                            "Server stopped while item removal was in progress.",
                            now
                    );

                    case ITEM_REMOVED -> requireReview(
                            record.getDeliveryId(),
                            OrderDeliveryStage.ITEM_REMOVED,
                            "Delivery was interrupted after item removal. "
                                    + "Manual review is required before payout.",
                            now
                    );

                    case SETTLED, NEEDS_REVIEW -> {
                        // Không tự can thiệp bản ghi đã kết thúc.
                    }
                }

            } catch (RuntimeException exception) {
                OrderDeliveryRecord latest = repository.findById(
                        record.getDeliveryId()
                ).orElse(null);

                if (latest != null
                        && latest.getStage().isRecoverable()) {
                    requireReview(
                            latest.getDeliveryId(),
                            latest.getStage(),
                            exception.getMessage(),
                            System.currentTimeMillis()
                    );
                }
            }
        }
    }

    private boolean transition(
            UUID deliveryId,
            OrderDeliveryStage expected,
            OrderDeliveryStage target,
            OrderDeliveryStatus status,
            String reason,
            long now
    ) {
        Objects.requireNonNull(deliveryId, "deliveryId");
        Objects.requireNonNull(expected, "expected");
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(status, "status");

        if (now < 0) {
            throw new IllegalArgumentException(
                    "Invalid delivery timestamp."
            );
        }

        return repository.updateStage(
                deliveryId,
                expected,
                target,
                status,
                reason,
                now
        );
    }
            }
