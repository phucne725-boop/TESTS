package vn.phuc.pscore.endworld;

import vn.phuc.pscore.PSCore;

import java.util.Objects;

/** Initializes independent End worlds for ECO and SURVIVAL. */
public final class EndWorldFeatureModule implements PSCore.FeatureModule {

    private EndWorldService service;

    @Override
    public void enable(PSCore plugin) {
        Objects.requireNonNull(plugin, "plugin");
        service = new EndWorldService(plugin);
        service.initialize();

        plugin.getLogger().info(
                "Cluster End worlds enabled. ECO="
                        + service.isEnabled(vn.phuc.pscore.cluster.ClusterId.ECO)
                        + ", SURVIVAL="
                        + service.isEnabled(vn.phuc.pscore.cluster.ClusterId.SURVIVAL)
        );
    }

    public EndWorldService getService() {
        if (service == null) {
            throw new IllegalStateException("End world module is not enabled.");
        }
        return service;
    }

    @Override
    public void disable() {
        service = null;
    }
}
