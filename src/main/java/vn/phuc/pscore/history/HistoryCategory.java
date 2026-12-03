package vn.phuc.pscore.history;

import java.util.Locale;
import java.util.Optional;

public enum HistoryCategory {

    AH("Auction House"),
    ORDER("Đơn mua"),
    DIE("Chết"),
    KILL("Hạ gục"),
    SELL("Bán vật phẩm"),
    SHOP("Cửa hàng");

    private final String displayName;

    HistoryCategory(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<HistoryCategory> fromInput(String input) {
        if (input == null || input.isBlank()) {
            return Optional.empty();
        }

        String normalized = input.trim().toUpperCase(Locale.ROOT);

        try {
            return Optional.of(HistoryCategory.valueOf(normalized));
        } catch (IllegalArgumentException exception) {
            return Optional.empty();
        }
    }
}
