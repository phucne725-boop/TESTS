package vn.phuc.pscore.sell;

import java.util.List;
import java.util.Objects;

public record SellPriceBootstrapReport(
        boolean configurationLoaded,
        int configuredEntries,
        int inserted,
        int updated,
        int skipped,
        int failed,
        List<SellPriceConfigIssue> issues
) {
    public SellPriceBootstrapReport {
        if (configuredEntries < 0
                || inserted < 0
                || updated < 0
                || skipped < 0
                || failed < 0) {
            throw new IllegalArgumentException(
                    "Report counters cannot be negative."
            );
        }

        Objects.requireNonNull(issues, "issues");
        issues = List.copyOf(issues);
    }

    public boolean isSuccessful() {
        return configurationLoaded && failed == 0
                && issues.isEmpty();
    }

    public int getProcessedCount() {
        return inserted + updated + skipped + failed;
    }
}
