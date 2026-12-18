package vn.phuc.pscore.endworld;

import vn.phuc.pscore.PSCore;

import java.util.Objects;

/** Registers and initializes the persistent End-world service. */
public final class EndWorldFeatureModule implements PSCore.FeatureModule {

    private EndWorldService service;

    @Override
    public void enable(PSCore plugin) {
        Objects.requireNonNull(plugin, "plugin");

        service = new EndWorldService(plugin);
        service.initialize();

        plugin.getLogger().info(
                "End world service enabled. Access: "
                        + (service.isEnabled() ? "enabled" : "disabled")
        );
    }

    public EndWorldService getService() {
        if (service == null) {
            throw new IllegalStateException(
                    "End world module is not enabled."
            );
        }
        return service;
    }

    @Override
    public void disable() {
        service = null;
    }
}
