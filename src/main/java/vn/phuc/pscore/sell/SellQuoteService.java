package vn.phuc.pscore.sell;

import org.bukkit.Material;
import vn.phuc.pscore.economy.Money;

import java.util.ArrayList;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

public final class SellQuoteService {

    private final SellPriceCatalog catalog;

    public SellQuoteService(SellPriceCatalog catalog) {
        this.catalog = Objects.requireNonNull(catalog);
    }

    public SellQuote createQuote(
            Map<Material, Integer> requestedItems
    ) {
        Objects.requireNonNull(requestedItems);

        ArrayList<SellQuoteLine> lines = new ArrayList<>();

        for (Map.Entry<Material, Integer> requested
                : requestedItems.entrySet()) {

            Material material = Objects.requireNonNull(
                    requested.getKey()
            );
            Integer amount = Objects.requireNonNull(
                    requested.getValue()
            );

            if (amount <= 0 || material.isAir()) {
                continue;
            }

            Optional<Money> price =
                    catalog.getSellPrice(material);

            if (price.isEmpty()) {
                continue;
            }

            lines.add(new SellQuoteLine(
                    material,
                    amount,
                    price.get()
            ));
        }

        if (lines.isEmpty()) {
            throw new IllegalArgumentException(
                    "No sellable items were found."
            );
        }

        return new SellQuote(lines);
    }
}
