package vn.phuc.pscore.sell;

import org.bukkit.Material;

import java.util.Collection;
import java.util.Optional;

public interface SellPriceRepository {

    Optional<SellPriceEntry> find(Material material);

    Collection<SellPriceEntry> findAll();

    void save(SellPriceEntry entry);

    boolean delete(Material material);
}
