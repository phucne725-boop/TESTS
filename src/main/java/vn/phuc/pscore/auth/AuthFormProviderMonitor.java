
package vn.phuc.pscore.auth;

import java.time.Instant;
import java.util.Set;

public final class AuthFormProviderMonitor
        implements AuthFormProviderCheck {

    @Override
    public AuthFormProviderStatus check(
            AuthFormProvider provider,
            Set<AuthFormProviderCapability> capabilities
    ) {
        Instant now = Instant.now();

        if (provider == null) {
            return new AuthFormProviderStatus(
                    "unknown",
                    AuthFormProviderHealth.UNAVAILABLE,
                    Set.of(),
                    "Provider không tồn tại.",
                    now
            );
        }

        boolean available;

        try {
            available = provider.isAvailable();
        } catch (RuntimeException exception) {
            return new AuthFormProviderStatus(
                    provider.getProviderId(),
                    AuthFormProviderHealth.UNAVAILABLE,
                    Set.of(),
                    "Không thể kiểm tra provider.",
                    now
            );
        }

        return new AuthFormProviderStatus(
                provider.getProviderId(),
                available
                        ? AuthFormProviderHealth.AVAILABLE
                        : AuthFormProviderHealth.UNAVAILABLE,
                available ? capabilities : Set.of(),
                available
                        ? "Provider sẵn sàng."
                        : "Provider hiện không khả dụng.",
                now
        );
    }
}
