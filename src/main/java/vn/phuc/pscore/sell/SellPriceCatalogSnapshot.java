package vn.phuc.pscore.sell;

import org.bukkit.Material;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

public final class SellPriceCatalogSnapshot {

    private final Map<Material, SellPriceEntry> entries;
    private final long createdAt;

    private SellPriceCatalogSnapshot(
            Map<Material, SellPriceEntry> entries,
            long createdAt
    ) {
        EnumMap<Material, SellPriceEntry> copy =
                new EnumMap<>(Material.class);

        copy.putAll(entries);

        this.entries = Collections.unmodifiableMap(copy);
        this.createdAt = createdAt;
    }

    public static SellPriceCatalogSnapshot capture(
            SellPriceCatalog catalog
    ) {
        Objects.requireNonNull(catalog, "catalog");

        EnumMap<Material, SellPriceEntry> snapshot =
                new EnumMap<>(Material.class);

        Collection<SellPriceEntry> source = catalog.getAll();

        for (SellPriceEntry entry : source) {
            SellPriceEntry previous = snapshot.put(
                    entry.getMaterial(),
                    entry
            );

            if (previous != null) {
                throw new IllegalStateException(
                        "Duplicate material in sell price catalog: "
                                + entry.getMaterial()
                );
            }
        }

        return new SellPriceCatalogSnapshot(
                snapshot,
                System.currentTimeMillis()
        );
    }

    public Optional<SellPriceEntry> find(Material material) {
        Objects.requireNonNull(material, "material");
        return Optional.ofNullable(entries.get(material));
    }

    public Collection<SellPriceEntry> getAll() {
        return entries.values();
    }

    public List<SellPriceEntry> getSellableEntries() {
        List<SellPriceEntry> result = new ArrayList<>();

        for (SellPriceEntry entry : entries.values()) {
            if (entry.isSellable()) {
                result.add(entry);
            }
        }

        return List.copyOf(result);
    }

    public int size() {
        return entries.size();
    }

    public long getSellableCount() {
        return entries.values().stream()
                .filter(SellPriceEntry::isSellable)
                .count();
    }

    public long getDisabledCount() {
        return entries.values().stream()
                .filter(entry -> !entry.isSellable())
                .count();
    }

    public long getCreatedAt() {
        return createdAt;
    }
}
