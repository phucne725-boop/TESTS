package vn.phuc.pscore.sell;

import org.bukkit.Material;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SellPriceAuditRepository {

    void append(SellPriceAuditEntry entry);

    List<SellPriceAuditEntry> findByMaterial(
            Material material,
            int limit
    );

    List<SellPriceAuditEntry> findByActor(
            UUID actorUuid,
            int limit
    );

    Optional<SellPriceAuditEntry> findById(String auditId);
}
