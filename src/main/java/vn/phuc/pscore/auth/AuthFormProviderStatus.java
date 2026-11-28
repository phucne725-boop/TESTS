
package vn.phuc.pscore.auth;

import java.time.Instant;
import java.util.Objects;
import java.util.Set;

public record AuthFormProviderStatus(
        String providerId,
        AuthFormProviderHealth health,
        Set<AuthFormProviderCapability> capabilities,
        String detail,
        Instant checkedAt
) {

    public AuthFormProviderStatus {
        Objects.requireNonNull(providerId);
        Objects.requireNonNull(health);
        Objects.requireNonNull(capabilities);
        Objects.requireNonNull(checkedAt);

        if (providerId.isBlank()) {
            throw new IllegalArgumentException(
                    "Provider ID cannot be blank."
            );
        }

        capabilities = Set.copyOf(capabilities);
        detail = detail == null ? "" : detail;
    }

    public boolean isAvailable() {
        return health == AuthFormProviderHealth.AVAILABLE;
    }

    public boolean supports(
            AuthFormProviderCapability capability
    ) {
        return capabilities.contains(capability);
    }
}
