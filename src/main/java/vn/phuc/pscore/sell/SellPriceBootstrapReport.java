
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

    /**
     * Invalid individual rows are reported as warnings and skipped by the
     * loader. They must not disable the whole plugin when the YAML file itself
     * was parsed and the remaining prices were imported successfully.
     *
     * Structural configuration failures are represented by
     * configurationLoaded == false, while database/import failures are
     * represented by failed > 0.
     */
    public boolean isSuccessful() {
        return configurationLoaded && failed == 0;
    }

    public int getProcessedCount() {
        return inserted + updated + skipped + failed;
    }
}
