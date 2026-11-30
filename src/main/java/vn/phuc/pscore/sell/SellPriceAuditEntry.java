package vn.phuc.pscore.sell;

import org.bukkit.Material;

import java.util.Objects;
import java.util.UUID;

public final class SellPriceAuditEntry {

    private final String auditId;
    private final Material material;
    private final SellPriceAuditAction action;
    private final Long previousPrice;
    private final Long newPrice;
    private final UUID actorUuid;
    private final String actorName;
    private final String details;
    private final long createdAt;

    public SellPriceAuditEntry(
            String auditId,
            Material material,
            SellPriceAuditAction action,
            Long previousPrice,
            Long newPrice,
            UUID actorUuid,
            String actorName,
            String details,
            long createdAt
    ) {
        this.auditId = requireText(auditId, "auditId");
        this.material = Objects.requireNonNull(material);
        this.action = Objects.requireNonNull(action);
        this.actorUuid = actorUuid;
        this.actorName = requireText(actorName, "actorName");
        this.details = details == null ? "" : details;

        if (material.isAir()) {
            throw new IllegalArgumentException("AIR is not auditable.");
        }
        if (previousPrice != null && previousPrice < 0) {
            throw new IllegalArgumentException("Invalid previous price.");
        }
        if (newPrice != null && newPrice < 0) {
            throw new IllegalArgumentException("Invalid new price.");
        }
        if (createdAt < 0) {
            throw new IllegalArgumentException("Invalid timestamp.");
        }

        this.previousPrice = previousPrice;
        this.newPrice = newPrice;
        this.createdAt = createdAt;
    }

    private static String requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " cannot be blank.");
        }
        return value;
    }

    public String getAuditId() {
        return auditId;
    }

    public Material getMaterial() {
        return material;
    }

    public SellPriceAuditAction getAction() {
        return action;
    }

    public Long getPreviousPrice() {
        return previousPrice;
    }

    public Long getNewPrice() {
        return newPrice;
    }

    public UUID getActorUuid() {
        return actorUuid;
    }

    public String getActorName() {
        return actorName;
    }

    public String getDetails() {
        return details;
    }

    public long getCreatedAt() {
        return createdAt;
    }
}
