package vn.phuc.pscore.auth;

import org.bukkit.plugin.Plugin;

import java.util.Objects;

public final class PaperDialogProviderRegistrar {

    private final AuthFormProviderRegistry registry;
    private final Plugin plugin;

    private PaperDialogFormProvider provider;

    public PaperDialogProviderRegistrar(
            Plugin plugin,
            AuthFormProviderRegistry registry
    ) {
        this.plugin = Objects.requireNonNull(plugin);
        this.registry = Objects.requireNonNull(registry);
    }

    public synchronized PaperDialogFormProvider register() {
        if (provider != null) {
            return provider;
        }

        PaperDialogFormProvider created =
                PaperDialogFormProviderFactory.create(plugin);

        if (!created.isAvailable()) {
            plugin.getLogger().warning(
                    "Paper Dialog API is unavailable; Java auth forms "
                            + "will not be registered."
            );

            return null;
        }

        registry.register(created);
        provider = created;

        plugin.getLogger().info(
                "Registered Java authentication provider: paper-dialog"
        );

        return provider;
    }

    public synchronized PaperDialogFormProvider getProvider() {
        return provider;
    }

    public synchronized void unregister() {
        if (provider == null) {
            return;
        }

        registry.unregister(provider.getProviderId());
        provider.shutdown();
        provider = null;
    }
}
