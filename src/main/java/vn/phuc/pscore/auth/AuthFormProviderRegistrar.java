
package vn.phuc.pscore.auth;

import org.bukkit.plugin.Plugin;

import java.util.Objects;

public final class AuthFormProviderRegistrar {

    private final AuthFormProviderRegistry registry;
    private final FloodgateFormProviderFactory floodgateFactory;

    public AuthFormProviderRegistrar(
            AuthFormProviderRegistry registry,
            FloodgateFormProviderFactory floodgateFactory
    ) {
        this.registry = Objects.requireNonNull(registry);
        this.floodgateFactory =
                Objects.requireNonNull(floodgateFactory);
    }

    public boolean registerFloodgate(Plugin plugin) {
        return floodgateFactory.create(plugin)
                .map(provider -> {
                    registry.register(provider);
                    return true;
                })
                .orElse(false);
    }

    public void clear() {
        registry.clear();
    }
}
