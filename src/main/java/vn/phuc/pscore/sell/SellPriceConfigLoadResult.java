package vn.phuc.pscore.sell;

import java.io.File;
import java.util.List;
import java.util.Objects;

public record SellPriceConfigLoadResult(
        File source,
        SellPriceConfigDocument document,
        List<SellPriceConfigIssue> issues,
        boolean loaded
) {
    public SellPriceConfigLoadResult {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(document, "document");
        Objects.requireNonNull(issues, "issues");

        issues = List.copyOf(issues);
    }

    public boolean hasIssues() {
        return !issues.isEmpty();
    }

    public boolean isValid() {
        return loaded && issues.isEmpty();
    }
}
