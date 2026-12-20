package vn.phuc.pscore.sell;

import org.bukkit.Material;
import vn.phuc.pscore.economy.Money;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public final class SellPriceAdminService {

    private final SellPriceCatalog catalog;
    private final SellPriceAuditRepository auditRepository;

    public SellPriceAdminService(
            SellPriceCatalog catalog,
            SellPriceAuditRepository auditRepository
    ) {
        this.catalog = Objects.requireNonNull(catalog);
        this.auditRepository = Objects.requireNonNull(auditRepository);
    }

    public SellPriceChangeResult setPrice(
            Material material,
            Money price,
            UUID actorUuid,
            String actorName
    ) {
        Objects.requireNonNull(material);
        Objects.requireNonNull(price);
        validateActor(actorName);

        Optional<SellPriceEntry> previous = catalog.find(material);

        SellPriceEntry updated = catalog.setPrice(material, price);

        boolean auditSaved = appendAudit(
                material,
                price.isZero()
                        ? SellPriceAuditAction.DISABLE
                        : SellPriceAuditAction.SET_PRICE,
                previous.map(entry ->
                        entry.getUnitPrice().getAmount()).orElse(null),
                price.getAmount(),
                actorUuid,
                actorName,
                "Price changed through administration service."
        );

        return new SellPriceChangeResult(
                true,
                previous.orElse(null),
                updated,
                auditSaved,
                auditSaved
                        ? "Sell price updated."
                        : "Price updated, but audit history could not be saved."
        );
    }

    /**
     * Kiểm tra giá của vật phẩm đã từng được nhân viên chỉnh thủ công hay chưa.
     *
     * Các bản ghi do bootstrap mặc định tạo có actorName là "PSCore".
     * Bất kỳ actor nào khác đều được xem là thay đổi thủ công và phải được giữ lại
     * khi cập nhật bảng giá mặc định từ resource.
     */
    public boolean hasManualOverride(Material material) {
        Objects.requireNonNull(material, "material");

        return auditRepository.findByMaterial(material, 500).stream()
                .anyMatch(entry ->
                        !"PSCore".equalsIgnoreCase(entry.getActorName())
                );
    }

    public SellPriceChangeResult disable(
            Material material,
            UUID actorUuid,
            String actorName
    ) {
        Objects.requireNonNull(material);
        validateActor(actorName);

        Optional<SellPriceEntry> previous = catalog.find(material);

        if (previous.isEmpty() || !previous.get().isSellable()) {
            return new SellPriceChangeResult(
                    false,
                    previous.orElse(null),
                    previous.orElse(null),
                    true,
                    "No active sell price needs to be disabled."
            );
        }

        boolean disabled = catalog.disable(material);

        if (!disabled) {
            return new SellPriceChangeResult(
                    false,
                    previous.get(),
                    previous.get(),
                    true,
                    "Sell price could not be disabled."
            );
        }

        SellPriceEntry current = catalog.find(material).orElseThrow();

        boolean auditSaved = appendAudit(
                material,
                SellPriceAuditAction.DISABLE,
                previous.get().getUnitPrice().getAmount(),
                0L,
                actorUuid,
                actorName,
                "Sell price disabled."
        );

        return new SellPriceChangeResult(
                true,
                previous.get(),
                current,
                auditSaved,
                auditSaved
                        ? "Sell price disabled."
                        : "Price disabled, but audit history could not be saved."
        );
    }

    public SellPriceChangeResult remove(
            Material material,
            UUID actorUuid,
            String actorName
    ) {
        Objects.requireNonNull(material);
        validateActor(actorName);

        Optional<SellPriceEntry> previous = catalog.find(material);

        if (previous.isEmpty()) {
            return new SellPriceChangeResult(
                    false,
                    null,
                    null,
                    true,
                    "Sell price entry does not exist."
            );
        }

        boolean removed = catalog.remove(material);

        if (!removed) {
            return new SellPriceChangeResult(
                    false,
                    previous.get(),
                    previous.get(),
                    true,
                    "Sell price entry could not be removed."
            );
        }

        boolean auditSaved = appendAudit(
                material,
                SellPriceAuditAction.REMOVE,
                previous.get().getUnitPrice().getAmount(),
                null,
                actorUuid,
                actorName,
                "Sell price entry removed."
        );

        return new SellPriceChangeResult(
                true,
                previous.get(),
                null,
                auditSaved,
                auditSaved
                        ? "Sell price entry removed."
                        : "Entry removed, but audit history could not be saved."
        );
    }

    private boolean appendAudit(
            Material material,
            SellPriceAuditAction action,
            Long previousPrice,
            Long newPrice,
            UUID actorUuid,
            String actorName,
            String details
    ) {
        SellPriceAuditEntry entry = new SellPriceAuditEntry(
                UUID.randomUUID().toString(),
                material,
                action,
                previousPrice,
                newPrice,
                actorUuid,
                actorName,
                details,
                System.currentTimeMillis() / 1000L
        );

        try {
            auditRepository.append(entry);
            return true;
        } catch (RuntimeException exception) {
            return false;
        }
    }

    private static void validateActor(String actorName) {
        if (actorName == null || actorName.isBlank()) {
            throw new IllegalArgumentException(
                    "Actor name cannot be blank."
            );
        }
    }
}
