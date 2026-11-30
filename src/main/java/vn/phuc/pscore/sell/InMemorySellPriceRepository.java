package vn.phuc.pscore.sell;

import org.bukkit.Material;

import java.util.Collection;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;

public final class InMemorySellPriceRepository
        implements SellPriceRepository {

    private final Map<Material, SellPriceEntry> entries =
            new EnumMap<>(Material.class);

    @Override
    public synchronized Optional<SellPriceEntry> find(
            Material material
    ) {
        return Optional.ofNullable(entries.get(material));
    }

    @Override
    public synchronized Collection<SellPriceEntry> findAll() {
        return java.util.List.copyOf(entries.values());
    }

    @Override
    public synchronized void save(SellPriceEntry entry) {
        entries.put(entry.getMaterial(), entry);
    }

    @Override
    public synchronized boolean delete(Material material) {
        return entries.remove(material) != null;
    }
        }
