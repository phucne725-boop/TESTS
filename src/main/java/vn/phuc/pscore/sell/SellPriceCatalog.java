package vn.phuc.pscore.sell;

import org.bukkit.Material;
import vn.phuc.pscore.economy.Money;

import java.util.Collection;
import java.util.Objects;
import java.util.Optional;

public final class SellPriceCatalog {

    private final SellPriceRepository repository;

    public SellPriceCatalog(SellPriceRepository repository) {
        this.repository = Objects.requireNonNull(repository);
    }

    public Optional<SellPriceEntry> find(Material material) {
        return repository.find(material);
    }

    public Optional<Money> getSellPrice(Material material) {
        return repository.find(material)
                .filter(SellPriceEntry::isSellable)
                .map(SellPriceEntry::getUnitPrice);
    }

    public Collection<SellPriceEntry> getAll() {
        return repository.findAll();
    }

    /**
     * Giá bằng 0 sẽ vô hiệu hóa việc bán vật phẩm.
     */
    public SellPriceEntry setPrice(
            Material material,
            Money price
    ) {
        Objects.requireNonNull(material);
        Objects.requireNonNull(price);

        boolean enabled = !price.isZero();

        SellPriceEntry entry = new SellPriceEntry(
                material,
                price,
                enabled,
                System.currentTimeMillis() / 1000L
        );

        repository.save(entry);
        return entry;
    }

    public boolean disable(Material material) {
        Objects.requireNonNull(material);

        Optional<SellPriceEntry> existing =
                repository.find(material);

        if (existing.isEmpty()) {
            return false;
        }

        SellPriceEntry disabled = new SellPriceEntry(
                material,
                Money.ZERO,
                false,
                System.currentTimeMillis() / 1000L
        );

        repository.save(disabled);
        return true;
    }

    public boolean remove(Material material) {
        return repository.delete(material);
    }
}
