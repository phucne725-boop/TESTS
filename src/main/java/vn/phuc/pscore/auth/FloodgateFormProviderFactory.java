
package vn.phuc.pscore.auth;

import org.bukkit.plugin.Plugin;

import java.util.Optional;

public final class FloodgateFormProviderFactory {

    public Optional<FloodgateFormProvider> create(
            Plugin plugin
    ) {
        try {
            FloodgateFormProvider provider =
                    new FloodgateFormProvider(plugin);

            if (!provider.isAvailable()) {
                return Optional.empty();
            }

            return Optional.of(provider);

        } catch (RuntimeException exception) {
            return Optional.empty();
        }
    }
}
