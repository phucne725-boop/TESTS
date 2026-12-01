package vn.phuc.pscore.sell;

import java.util.Objects;

public record SellPriceConfigIssue(
        String key,
        String reason
) {
    public SellPriceConfigIssue {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(reason, "reason");

        if (key.isBlank() || reason.isBlank()) {
            throw new IllegalArgumentException(
                    "Config issue fields cannot be blank."
            );
        }
    }
}
