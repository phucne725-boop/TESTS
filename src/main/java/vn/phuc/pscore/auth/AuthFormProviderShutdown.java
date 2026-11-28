
package vn.phuc.pscore.auth;

import java.util.Objects;

public final class AuthFormProviderShutdown {

    private final AuthFormProviderRegistry registry;
    private final FloodgateFormProvider floodgateProvider;

    public AuthFormProviderShutdown(
            AuthFormProviderRegistry registry,
            FloodgateFormProvider floodgateProvider
    ) {
        this.registry = Objects.requireNonNull(registry);
        this.floodgateProvider = floodgateProvider;
    }

    public void shutdown() {
        if (floodgateProvider != null) {
            floodgateProvider.shutdown();
        }

        registry.clear();
    }
}
