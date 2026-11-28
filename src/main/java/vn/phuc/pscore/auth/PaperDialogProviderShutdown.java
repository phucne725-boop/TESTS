package vn.phuc.pscore.auth;

import java.util.Objects;

public final class PaperDialogProviderShutdown {

    private final AuthFormProviderRegistry registry;
    private final PaperDialogFormProvider provider;

    public PaperDialogProviderShutdown(
            AuthFormProviderRegistry registry,
            PaperDialogFormProvider provider
    ) {
        this.registry = Objects.requireNonNull(registry);
        this.provider = Objects.requireNonNull(provider);
    }

    public void shutdown() {
        registry.unregister(provider.getProviderId());
        provider.shutdown();
    }
}
