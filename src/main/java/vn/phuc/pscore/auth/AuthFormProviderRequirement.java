
package vn.phuc.pscore.auth;

import java.util.Set;

public record AuthFormProviderRequirement(
        Set<AuthFormProviderCapability> capabilities
) {
    public AuthFormProviderRequirement {
        capabilities = Set.copyOf(capabilities);
    }

    public boolean isSatisfiedBy(
            AuthFormProviderStatus status
    ) {
        if (status == null || !status.isAvailable()) {
            return false;
        }

        return status.capabilities().containsAll(
                capabilities
        );
    }
}
