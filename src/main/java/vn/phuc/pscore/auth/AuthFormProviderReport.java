
package vn.phuc.pscore.auth;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

public record AuthFormProviderReport(
        List<AuthFormProviderStatus> providers,
        Instant generatedAt
) {
    public AuthFormProviderReport {
        providers = List.copyOf(providers);
        Objects.requireNonNull(generatedAt);
    }

    public long availableCount() {
        return providers.stream()
                .filter(AuthFormProviderStatus::isAvailable)
                .count();
    }

    public long unavailableCount() {
        return providers.size() - availableCount();
    }

    public boolean hasAvailableProvider(
            AuthFormProviderRequirement requirement
    ) {
        return providers.stream().anyMatch(
                requirement::isSatisfiedBy
        );
    }
}
