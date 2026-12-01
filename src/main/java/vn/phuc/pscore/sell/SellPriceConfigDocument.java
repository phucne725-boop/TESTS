package vn.phuc.pscore.sell;

import java.util.List;
import java.util.Objects;

public record SellPriceConfigDocument(
        List<SellPriceConfigEntry> entries
) {
    public SellPriceConfigDocument {
        Objects.requireNonNull(entries, "entries");
        entries = List.copyOf(entries);
    }

    public int size() {
        return entries.size();
    }

    public boolean isEmpty() {
        return entries.isEmpty();
    }
}
