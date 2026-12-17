package vn.phuc.pscore.info;

import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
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

        Bukkit.getPluginManager().registerEvents(
                controller,
                plugin
        );

        PluginCommand command = plugin.getCommand("info");

        if (command == null) {
            throw new IllegalStateException(
                    "Command 'info' is missing from plugin.yml."
            );
        }

        command.setExecutor(controller);

        plugin.getLogger().info(
                "Owner Server Info menu enabled."
        );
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
