package vn.phuc.pscore.auction.order.delivery;

import org.bukkit.block.BlockState;
import org.bukkit.block.ShulkerBox;
import org.bukkit.entity.Player;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.ItemStack;
import vn.phuc.pscore.auction.order.OrderListing;
import vn.phuc.pscore.auction.order.OrderService;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** Delivery escrow and player-owned receive warehouse. All Bukkit inventory work runs on the server thread. */
public final class OrderDeliveryService {

    private static final int PAYLOAD_VERSION = 1;
    private static final int MAX_PAYLOAD_STACKS = 256;
    private static final int MAX_STACK_BYTES = 1_048_576;
    private static final int MAX_PAYLOAD_BYTES = 8_388_608;

    private final OrderDeliveryRepository repository;
    private final OrderDeliveryMatcher matcher;
    private final OrderService orderService;

    public OrderDeliveryService(
            OrderDeliveryRepository repository,
            OrderDeliveryMatcher matcher,
            OrderService orderService
    ) {
        this.repository = Objects.requireNonNull(repository, "repository");
        this.matcher = Objects.requireNonNull(matcher, "matcher");
        this.orderService = Objects.requireNonNull(orderService, "orderService");
    }

    public OrderDeliveryRecord prepare(OrderDeliveryRequest request) {
        Objects.requireNonNull(request, "request");
        ItemStack offered = request.getOfferedItem();
        if (offered == null || offered.getType().isAir()) {
            throw new IllegalArgumentException("Invalid offered item.");
        }

        OrderDeliveryPlan plan = matcher.createPlan(
                request.getRequirement(), offered, request.getRemainingQuantity()
        );
        if (!plan.matches() || plan.getAcceptedAmount() <= 0) {
            throw new IllegalArgumentException(
                    plan.getReason().isBlank() ? "Item does not match this order." : plan.getReason()
            );
        }

        ItemStack accepted = offered.clone();
        accepted.setAmount(plan.getAcceptedAmount());
        return savePrepared(
                request.getOrderId(), request.getSupplierUuid(), offered,
                encodeItems(List.of(accepted)), plan.getOfferedAmount(),
                plan.getAcceptedAmount(), request.getCreatedAt()
        );
    }

    /** Legacy Shulker path. The backup is not claimable because it is the complete original box. */
    public OrderDeliveryRecord prepareCustom(
            UUID orderId,
            UUID supplierUuid,
            ItemStack recoveryItem,
            int offeredAmount,
            int acceptedAmount,
            long now
    ) {
        validateCustom(orderId, supplierUuid, recoveryItem, offeredAmount, acceptedAmount, now);
        return savePrepared(
                orderId, supplierUuid, recoveryItem, null,
                offeredAmount, acceptedAmount, now
        );
    }

    /** Stores only the exact accepted stacks; the recovery item remains separate. */
    public OrderDeliveryRecord prepareCustom(
            UUID orderId,
            UUID supplierUuid,
            ItemStack recoveryItem,
            List<ItemStack> acceptedItems,
            int offeredAmount,
            int acceptedAmount,
            long now
    ) {
        validateCustom(orderId, supplierUuid, recoveryItem, offeredAmount, acceptedAmount, now);
        byte[] payload = encodeItems(acceptedItems);
        if (countItems(acceptedItems) != acceptedAmount) {
            throw new IllegalArgumentException("Accepted payload quantity does not match accepted amount.");
        }
        return savePrepared(
                orderId, supplierUuid, recoveryItem, payload,
                offeredAmount, acceptedAmount, now
        );
    }

    private void validateCustom(
            UUID orderId,
            UUID supplierUuid,
            ItemStack recoveryItem,
            int offeredAmount,
            int acceptedAmount,
            long now
    ) {
        Objects.requireNonNull(orderId, "orderId");
        Objects.requireNonNull(supplierUuid, "supplierUuid");
        if (recoveryItem == null || recoveryItem.getType().isAir()
                || offeredAmount <= 0 || acceptedAmount <= 0
                || acceptedAmount > offeredAmount || now < 0) {
            throw new IllegalArgumentException("Invalid custom delivery data.");
        }
    }

    private OrderDeliveryRecord savePrepared(
            UUID orderId,
            UUID supplierUuid,
            ItemStack recoveryItem,
            byte[] acceptedPayload,
            int offeredAmount,
            int acceptedAmount,
            long now
    ) {
        String claimStatus = acceptedPayload == null ? "UNAVAILABLE" : "PENDING";
        OrderDeliveryRecord record = new OrderDeliveryRecord(
                UUID.randomUUID(), orderId, supplierUuid,
                recoveryItem.serializeAsBytes(), acceptedPayload,
                offeredAmount, acceptedAmount, offeredAmount - acceptedAmount,
                0, 0, claimStatus,
                OrderDeliveryStatus.PREPARED,
                OrderDeliveryStage.PREPARED,
                "", now, now, 0L
        );
        repository.save(record);
        return record;
    }

    public Optional<OrderDeliveryRecord> find(UUID deliveryId) {
        return repository.findById(Objects.requireNonNull(deliveryId, "deliveryId"));
    }

    public List<OrderDeliveryRecord> getOrderHistory(UUID orderId) {
        return repository.findByOrder(Objects.requireNonNull(orderId, "orderId"));
    }

    public List<OrderDeliveryRecord> getClaimableDeliveries(UUID orderId) {
        return repository.findClaimableByOrder(Objects.requireNonNull(orderId, "orderId"));
    }

    public List<ItemStack> getClaimPreview(OrderDeliveryRecord record) {
        Objects.requireNonNull(record, "record");
        byte[] payload = record.getAcceptedItemData();
        return payload == null ? List.of() : decodeItems(payload);
    }

    public boolean markRemovalStarted(UUID deliveryId, long now) {
        return transition(deliveryId, OrderDeliveryStage.PREPARED,
                OrderDeliveryStage.ITEM_REMOVAL_STARTED, OrderDeliveryStatus.PREPARED, "", now);
    }

    public boolean markItemRemoved(UUID deliveryId, long now) {
        return transition(deliveryId, OrderDeliveryStage.ITEM_REMOVAL_STARTED,
                OrderDeliveryStage.ITEM_REMOVED, OrderDeliveryStatus.PREPARED, "", now);
    }

    public boolean complete(UUID deliveryId, long now) {
        Objects.requireNonNull(deliveryId, "deliveryId");
        if (now < 0) throw new IllegalArgumentException("Invalid delivery timestamp.");
        OrderDeliveryRecord record = repository.findById(deliveryId).orElse(null);
        if (record == null) return false;
        if (record.getStage() == OrderDeliveryStage.SETTLED) {
            return record.getStatus() == OrderDeliveryStatus.COMPLETED;
        }
        if (record.getStage() != OrderDeliveryStage.ITEM_REMOVED) return false;
        return orderService.settleDelivery(record, now);
    }

    public boolean cancel(UUID deliveryId, long now) {
        return transition(deliveryId, OrderDeliveryStage.PREPARED,
                OrderDeliveryStage.SETTLED, OrderDeliveryStatus.CANCELLED, "", now);
    }

    /** Cancels after the controller has restored the exact inventory snapshot. */
    public boolean cancelAfterRollback(
            UUID deliveryId,
            OrderDeliveryStage expectedStage,
            long now
    ) {
        if (expectedStage != OrderDeliveryStage.ITEM_REMOVAL_STARTED) return false;
        return transition(deliveryId, expectedStage, OrderDeliveryStage.SETTLED,
                OrderDeliveryStatus.CANCELLED, "Inventory snapshot restored before settlement.", now);
    }

    public boolean requireReview(
            UUID deliveryId,
            OrderDeliveryStage expectedStage,
            String reason,
            long now
    ) {
        if (expectedStage == null || !expectedStage.isRecoverable()) return false;
        return transition(deliveryId, expectedStage, OrderDeliveryStage.NEEDS_REVIEW,
                OrderDeliveryStatus.NEEDS_REVIEW, reason, now);
    }

    /** Recover completed removals by completing payment; uncertain removals require review. */
    public void recoverPending() {
        // A claim interrupted by restart is not issued again automatically:
        // player data may already have been saved before the DB checkpoint.
        repository.recoverInterruptedClaims(System.currentTimeMillis());

        for (OrderDeliveryRecord record : repository.findRecoverable()) {
            long now = System.currentTimeMillis();
            try {
                switch (record.getStage()) {
                    case PREPARED -> cancel(record.getDeliveryId(), now);
                    case ITEM_REMOVAL_STARTED -> requireReview(
                            record.getDeliveryId(), OrderDeliveryStage.ITEM_REMOVAL_STARTED,
                            "Server stopped during item removal; inventory state is ambiguous.", now);
                    case ITEM_REMOVED -> complete(record.getDeliveryId(), now);
                    case SETTLED, NEEDS_REVIEW -> { }
                }
            } catch (RuntimeException exception) {
                OrderDeliveryRecord latest = repository.findById(record.getDeliveryId()).orElse(null);
                if (latest != null && latest.getStage().isRecoverable()) {
                    requireReview(latest.getDeliveryId(), latest.getStage(),
                            safeMessage(exception), System.currentTimeMillis());
                }
            }
        }
    }

    /** Lists deliveries still waiting in this order's receive warehouse. */
    public List<OrderDeliveryRecord> findClaimableByOwner(UUID ownerUuid, UUID orderId) {
        OrderListing order = orderService.find(orderId).orElse(null);
        if (order == null || !order.getOwnerUuid().equals(ownerUuid)) return List.of();

        // Rebuild a safe claim payload for completed pre-V22 deliveries where
        // offered_item_data still contains the original stack/Shulker backup.
        for (OrderDeliveryRecord legacy : repository.findByOrder(orderId)) {
            if (legacy.getAcceptedItemData() != null
                    || !"UNAVAILABLE".equals(legacy.getClaimStatus())
                    || legacy.getStage() != OrderDeliveryStage.SETTLED
                    || legacy.getStatus() != OrderDeliveryStatus.COMPLETED) {
                continue;
            }
            try {
                List<ItemStack> recovered = recoverLegacyAcceptedItems(legacy, order);
                if (!recovered.isEmpty()
                        && countItems(recovered) == legacy.getAcceptedAmount()) {
                    repository.setLegacyAcceptedPayload(
                            legacy.getDeliveryId(), encodeItems(recovered), System.currentTimeMillis());
                }
            } catch (RuntimeException ignored) {
                // Leave un-reconstructable historical deliveries unavailable; never guess or issue the backup item.
            }
        }
        return repository.findClaimableByOrder(orderId);
    }

    private List<ItemStack> recoverLegacyAcceptedItems(
            OrderDeliveryRecord record,
            OrderListing order
    ) {
        ItemStack original = ItemStack.deserializeBytes(record.getOfferedItemData());
        if (original == null || original.getType().isAir()) return List.of();

        if (original.getItemMeta() instanceof BlockStateMeta blockMeta) {
            BlockState state = blockMeta.getBlockState();
            if (state instanceof ShulkerBox shulker) {
                List<ItemStack> accepted = new ArrayList<>();
                int remaining = record.getAcceptedAmount();
                for (ItemStack content : shulker.getInventory().getContents()) {
                    if (remaining <= 0) break;
                    if (content == null || content.getType().isAir()
                            || !matcher.matches(order.getRequirement(), content)) continue;
                    int take = Math.min(content.getAmount(), remaining);
                    ItemStack part = content.clone();
                    part.setAmount(take);
                    accepted.add(part);
                    remaining -= take;
                }
                return remaining == 0 ? List.copyOf(accepted) : List.of();
            }
        }

        if (!matcher.matches(order.getRequirement(), original)
                || original.getAmount() < record.getAcceptedAmount()) return List.of();
        ItemStack accepted = original.clone();
        accepted.setAmount(record.getAcceptedAmount());
        return List.of(accepted);
    }

    /** Claims up to the requested amount. If inventory is full, uninserted items remain in the warehouse. */
    public ClaimResult claim(
            Player player,
            UUID orderId,
            UUID deliveryId,
            int requestedAmount
    ) {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(orderId, "orderId");
        Objects.requireNonNull(deliveryId, "deliveryId");
        if (requestedAmount <= 0) return ClaimResult.failed("Số lượng nhận phải lớn hơn 0.");

        OrderListing order = orderService.find(orderId).orElse(null);
        if (order == null || !order.getOwnerUuid().equals(player.getUniqueId())) {
            return ClaimResult.failed("Bạn không phải chủ đơn này.");
        }

        OrderDeliveryRecord record = repository.findById(deliveryId).orElse(null);
        if (record == null || !record.getOrderId().equals(orderId) || !record.isClaimable()) {
            return ClaimResult.failed("Delivery không còn hàng để nhận.");
        }

        int expectedClaimed = record.getClaimedAmount();
        int amount = Math.min(requestedAmount, record.getUnclaimedAmount());
        if (amount <= 0) return ClaimResult.failed("Delivery này đã được nhận đủ.");

        if (!repository.reserveClaim(
                player.getUniqueId(), orderId, deliveryId,
                expectedClaimed, amount, System.currentTimeMillis())) {
            return ClaimResult.failed("Delivery vừa được cập nhật. Hãy mở lại kho nhận hàng.");
        }

        try {
            List<ItemStack> currentPayload = decodeItems(record.getAcceptedItemData());
            if (countItems(currentPayload) != record.getUnclaimedAmount()) {
                throw new IllegalStateException(
                        "Claim payload count does not match the delivery's unclaimed amount."
                );
            }

            List<ItemStack> selected = selectPayloadRange(currentPayload, amount);
            List<ItemStack> notSelected = selectPayloadRemainder(currentPayload, amount);
            if (countItems(selected) != amount) {
                repository.finishClaim(
                        deliveryId,
                        expectedClaimed,
                        expectedClaimed,
                        record.getAcceptedItemData(),
                        expectedClaimed == 0 ? "PENDING" : "PARTIAL",
                        System.currentTimeMillis()
                );
                return ClaimResult.failed("Payload delivery không khớp số lượng còn lại.");
            }

            Map<Integer, ItemStack> leftovers = player.getInventory().addItem(
                    selected.stream().map(ItemStack::clone).toArray(ItemStack[]::new));
            List<ItemStack> remainingSelected = new ArrayList<>();
            for (ItemStack leftover : leftovers.values()) {
                if (leftover != null && !leftover.getType().isAir() && leftover.getAmount() > 0) {
                    remainingSelected.add(leftover.clone());
                }
            }
            int leftoverAmount = countItems(remainingSelected);
            int insertedAmount = amount - leftoverAmount;

            if (insertedAmount > 0) {
                // Persist player inventory before releasing the database reservation.
                player.saveData();
            }

            List<ItemStack> remainingItems = new ArrayList<>(notSelected);
            remainingItems.addAll(remainingSelected);
            int payloadRemainingAmount = countItems(remainingItems);
            int newClaimed = expectedClaimed + insertedAmount;
            String nextState = newClaimed >= record.getAcceptedAmount()
                    ? "CLAIMED" : (newClaimed == 0 ? "PENDING" : "PARTIAL");
            byte[] remainingPayload = remainingItems.isEmpty()
                    ? null : encodeItems(remainingItems);
            if (payloadRemainingAmount != record.getAcceptedAmount() - newClaimed) {
                throw new IllegalStateException(
                        "Remaining item payload does not match the unclaimed count."
                );
            }

            if (!repository.finishClaim(
                    deliveryId, expectedClaimed, newClaimed,
                    remainingPayload, nextState, System.currentTimeMillis())) {
                return ClaimResult.failed(
                        "Đã đưa hàng vào túi nhưng không thể chốt trạng thái kho. "
                                + "Delivery được khóa kiểm tra để tránh phát trùng.");
            }

            if (insertedAmount <= 0) {
                return ClaimResult.failed("Túi đồ đã đầy; hàng vẫn còn nguyên trong kho đơn.");
            }
            return ClaimResult.success(insertedAmount, leftoverAmount,
                    leftoverAmount > 0
                            ? "Đã lấy được một phần; số còn lại vẫn nằm trong kho đơn."
                            : "Đã lấy hàng vào túi đồ.");

        } catch (RuntimeException exception) {
            // CLAIMING is intentionally not made claimable again here. On restart it becomes NEEDS_REVIEW.
            return ClaimResult.failed("Nhận hàng bị gián đoạn; delivery đã khóa để tránh nhân đôi. "
                    + safeMessage(exception));
        }
    }

    public ClaimResult claimAll(Player player, UUID orderId) {
        return claimAll(player, orderId, Integer.MAX_VALUE);
    }

    /** Claims up to the requested amount across all deliveries, oldest first. */
    public ClaimResult claimAll(Player player, UUID orderId, int requestedAmount) {
        Objects.requireNonNull(player, "player");
        if (requestedAmount <= 0) return ClaimResult.failed("Số lượng nhận phải lớn hơn 0.");

        List<OrderDeliveryRecord> records = findClaimableByOwner(player.getUniqueId(), orderId);
        int available = 0;
        for (OrderDeliveryRecord record : records) {
            available = Math.addExact(available, record.getUnclaimedAmount());
        }
        if (available <= 0) return ClaimResult.failed("Không có hàng đang chờ nhận.");

        int target = Math.min(requestedAmount, available);
        int claimed = 0;
        for (OrderDeliveryRecord record : records) {
            if (claimed >= target) break;
            int take = Math.min(target - claimed, record.getUnclaimedAmount());
            if (take <= 0) continue;

            ClaimResult result = claim(player, orderId, record.getDeliveryId(), take);
            claimed = Math.addExact(claimed, result.claimedAmount());
            if (!result.success() || result.unclaimedAmount() > 0) break;
        }

        int unclaimed = target - claimed;
        if (claimed <= 0) {
            return ClaimResult.failed("Túi đồ đã đầy hoặc không thể nhận; hàng vẫn còn trong kho đơn.");
        }
        return ClaimResult.success(
                claimed,
                unclaimed,
                unclaimed > 0
                        ? "Đã lấy " + claimed + "; còn " + unclaimed + " vật phẩm vẫn nằm trong kho đơn."
                        : "Đã lấy đủ " + claimed + " vật phẩm vào túi đồ."
        );
    }

    public int recoverInterruptedClaims() {
        return repository.recoverInterruptedClaims(System.currentTimeMillis());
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
        if (now < 0) throw new IllegalArgumentException("Invalid delivery timestamp.");
        return repository.updateStage(deliveryId, expected, target, status, reason, now);
    }

    private byte[] encodeItems(List<ItemStack> items) {
        if (items == null || items.isEmpty() || items.size() > MAX_PAYLOAD_STACKS) {
            throw new IllegalArgumentException("Accepted item payload is empty or too large.");
        }
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (DataOutputStream out = new DataOutputStream(bytes)) {
                out.writeInt(PAYLOAD_VERSION);
                out.writeInt(items.size());
                for (ItemStack item : items) {
                    if (item == null || item.getType().isAir() || item.getAmount() <= 0) {
                        throw new IllegalArgumentException("Accepted payload contains an invalid item.");
                    }
                    byte[] serialized = item.serializeAsBytes();
                    if (serialized.length == 0 || serialized.length > MAX_STACK_BYTES) {
                        throw new IllegalArgumentException("Serialized item exceeds allowed size.");
                    }
                    out.writeInt(serialized.length);
                    out.write(serialized);
                }
            }
            byte[] result = bytes.toByteArray();
            if (result.length > MAX_PAYLOAD_BYTES) throw new IllegalArgumentException("Payload is too large.");
            return result;
        } catch (IOException exception) {
            throw new IllegalStateException("Could not encode accepted delivery payload.", exception);
        }
    }

    private List<ItemStack> decodeItems(byte[] payload) {
        if (payload == null || payload.length == 0 || payload.length > MAX_PAYLOAD_BYTES) {
            throw new IllegalArgumentException("Invalid accepted delivery payload.");
        }
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(payload))) {
            if (in.readInt() != PAYLOAD_VERSION) throw new IllegalArgumentException("Unsupported payload version.");
            int count = in.readInt();
            if (count <= 0 || count > MAX_PAYLOAD_STACKS) throw new IllegalArgumentException("Invalid payload stack count.");
            List<ItemStack> items = new ArrayList<>(count);
            for (int index = 0; index < count; index++) {
                int length = in.readInt();
                if (length <= 0 || length > MAX_STACK_BYTES || length > in.available()) {
                    throw new IllegalArgumentException("Invalid serialized item length.");
                }
                byte[] serialized = in.readNBytes(length);
                if (serialized.length != length) throw new IllegalArgumentException("Incomplete item payload.");
                ItemStack item = ItemStack.deserializeBytes(serialized);
                if (item == null || item.getType().isAir() || item.getAmount() <= 0) {
                    throw new IllegalArgumentException("Payload contains an invalid item.");
                }
                items.add(item);
            }
            if (in.available() != 0) throw new IllegalArgumentException("Unexpected trailing payload data.");
            return List.copyOf(items);
        } catch (IOException exception) {
            throw new IllegalArgumentException("Could not decode delivery payload.", exception);
        }
    }

    private List<ItemStack> selectPayloadRange(List<ItemStack> items, int amount) {
        List<ItemStack> selected = new ArrayList<>();
        int remaining = amount;
        for (ItemStack item : items) {
            if (remaining <= 0) break;
            int take = Math.min(item.getAmount(), remaining);
            if (take > 0) {
                ItemStack part = item.clone();
                part.setAmount(take);
                selected.add(part);
                remaining -= take;
            }
        }
        if (remaining != 0) {
            throw new IllegalArgumentException("Payload does not contain the requested quantity.");
        }
        return List.copyOf(selected);
    }

    /** Items beyond the amount requested remain in the warehouse payload. */
    private List<ItemStack> selectPayloadRemainder(
            List<ItemStack> items,
            int amount
    ) {
        List<ItemStack> remainingItems = new ArrayList<>();
        int toSkip = amount;
        for (ItemStack item : items) {
            int stackAmount = item.getAmount();
            if (toSkip >= stackAmount) {
                toSkip -= stackAmount;
                continue;
            }
            int remainder = stackAmount - toSkip;
            if (remainder > 0) {
                ItemStack copy = item.clone();
                copy.setAmount(remainder);
                remainingItems.add(copy);
            }
            toSkip = 0;
        }
        if (toSkip != 0) {
            throw new IllegalArgumentException("Payload does not contain the requested quantity.");
        }
        return List.copyOf(remainingItems);
    }

    private int countItems(List<ItemStack> items) {
        int total = 0;
        for (ItemStack item : items) {
            if (item != null && !item.getType().isAir()) total = Math.addExact(total, item.getAmount());
        }
        return total;
    }

    private String safeMessage(RuntimeException exception) {
        String message = exception.getMessage();
        if (message == null || message.isBlank()) return exception.getClass().getSimpleName();
        return message.length() > 160 ? message.substring(0, 160) : message;
    }

    public record ClaimResult(boolean success, int claimedAmount, int unclaimedAmount, String message) {
        public static ClaimResult success(int claimedAmount, int unclaimedAmount, String message) {
            return new ClaimResult(true, claimedAmount, unclaimedAmount, message);
        }
        public static ClaimResult failed(String message) {
            return new ClaimResult(false, 0, 0, message);
        }
    }
    }
