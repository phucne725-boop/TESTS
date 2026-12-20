package vn.phuc.pscore.sell;

import org.bukkit.Material;
import vn.phuc.pscore.economy.Money;

import java.util.Collection;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

public final class SellPriceImporter {

    private final SellPriceAdminService adminService;
    private final SellPriceCatalog catalog;

    public SellPriceImporter(
            SellPriceAdminService adminService,
            SellPriceCatalog catalog
    ) {
        this.adminService = Objects.requireNonNull(adminService);
        this.catalog = Objects.requireNonNull(catalog);
    }

    public ImportReport importPrices(
            Collection<PriceInput> inputs,
            SellPriceImportMode mode,
            UUID actorUuid,
            String actorName
    ) {
        Objects.requireNonNull(inputs);
        Objects.requireNonNull(mode);

        if (actorName == null || actorName.isBlank()) {
            throw new IllegalArgumentException(
                    "Actor name cannot be blank."
            );
        }

        int inserted = 0;
        int updated = 0;
        int skipped = 0;
        int failed = 0;

        Set<Material> processed = EnumSet.noneOf(Material.class);

        for (PriceInput input : inputs) {
            if (input == null) {
                failed++;
                continue;
            }

            Material material = input.material();

            if (!processed.add(material)) {
                skipped++;
                continue;
            }

            SellPriceEntry existing = catalog.find(material).orElse(null);
            boolean exists = existing != null;

            if (mode == SellPriceImportMode.ONLY_MISSING && exists) {
                skipped++;
                continue;
            }

            if (mode == SellPriceImportMode.UPDATE_DEFAULTS
                    && adminService.hasManualOverride(material)) {
                skipped++;
                continue;
            }

            if (mode == SellPriceImportMode.UPDATE_DEFAULTS
                    && existing != null
                    && existing.isEnabled()
                    && existing.getUnitPrice().getAmount()
                            == input.price().getAmount()) {
                skipped++;
                continue;
            }

            try {
                SellPriceChangeResult result = adminService.setPrice(
                        material,
                        input.price(),
                        actorUuid,
                        actorName
                );

                if (!result.isChanged()) {
                    failed++;
                } else if (exists) {
                    updated++;
                } else {
                    inserted++;
                }
            } catch (RuntimeException exception) {
                failed++;
            }
        }

        return new ImportReport(
                inputs.size(),
                inserted,
                updated,
                skipped,
                failed
        );
    }

    public record PriceInput(
            Material material,
            Money price
    ) {
        public PriceInput {
            Objects.requireNonNull(material);
            Objects.requireNonNull(price);

            if (material.isAir()) {
                throw new IllegalArgumentException(
                        "AIR cannot be imported as a sell item."
                );
            }
        }
    }

    public record ImportReport(
            int total,
            int inserted,
            int updated,
            int skipped,
            int failed
    ) {
        public boolean isSuccessful() {
            return failed == 0;
        }
    }
}
