
package vn.phuc.pscore.auth;

import org.bukkit.plugin.Plugin;

import java.util.Objects;
import java.util.logging.Logger;

public final class AuthFormProviderStartupCheck {

    private final Plugin plugin;
    private final AuthFormProviderRegistry registry;

    public AuthFormProviderStartupCheck(
            Plugin plugin,
            AuthFormProviderRegistry registry
    ) {
        this.plugin = Objects.requireNonNull(plugin);
        this.registry = Objects.requireNonNull(registry);
    }

    public void report() {
        Logger logger = plugin.getLogger();

        if (registry.getProviderIds().isEmpty()) {
            logger.warning(
                    "No authentication form providers registered."
            );
            return;
        }

        for (String providerId : registry.getProviderIds()) {
            logger.info(
                    "Authentication form provider registered: "
                            + providerId
            );
        }
    }
}
