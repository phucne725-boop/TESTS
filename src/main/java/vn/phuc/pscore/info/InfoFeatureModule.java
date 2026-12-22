package vn.phuc.pscore.info;

import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.endworld.EndWorldFeatureModule;

import java.util.Objects;

public final class InfoFeatureModule implements PSCore.FeatureModule {

    private RestartService restartService;
    private InfoMenuController controller;

    @Override
    public void enable(PSCore plugin) {
        Objects.requireNonNull(plugin, "plugin");

        EndWorldFeatureModule endModule =
                plugin.requireFeature(EndWorldFeatureModule.class);

        restartService = new RestartService(plugin);

        controller = new InfoMenuController(
                plugin,
                endModule.getService(),
                restartService
        );

        controller.register();

        plugin.getLogger().info(
                "Owner Server Info menu enabled."
        );
    }

    public RestartService getRestartService() {
        if (restartService == null) {
            throw new IllegalStateException("InfoFeatureModule is not enabled.");
        }
        return restartService;
    }

    @Override
    public void disable() {
        if (restartService != null) {
            restartService.shutdown();
            restartService = null;
        }

        controller = null;
    }
}
