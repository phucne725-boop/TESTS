package vn.phuc.pscore.moderation;

import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.role.RoleDisplayService;

/**
 * Enables persistent bans, unbans and Anti-Cheat evidence tracking.
 */
public final class ModerationFeatureModule
        implements PSCore.FeatureModule {

    private SuspectDetectionListener suspectDetector;
    private AdvancedAntiCheatListener advancedDetector;

    @Override
    public void enable(PSCore plugin) {
        RoleDisplayService roles =
                plugin.requireFeature(RoleDisplayService.class);

        PlayerBanRepository repository =
                new PlayerBanRepository(
                        plugin.getDatabaseManager()
                );

        BanService banService = new BanService(
                plugin,
                repository
        );

        Bukkit.getPluginManager().registerEvents(
                banService,
                plugin
        );

        BanCommand banExecutor = new BanCommand(
                roles,
                banService
        );

        PluginCommand banCommand = requireCommand(
                plugin,
                "ban"
        );

        banCommand.setExecutor(
                (sender, command, label, args) -> {
                    banExecutor.execute(sender, args);
                    return true;
                }
        );

        banCommand.setTabCompleter(
                (sender, command, alias, args) ->
                        banExecutor.suggest(sender, args)
        );

        UnbanCommand unbanExecutor = new UnbanCommand(
                roles,
                banService
        );

        PluginCommand unbanCommand = requireCommand(
                plugin,
                "unban"
        );

        unbanCommand.setExecutor(unbanExecutor);
        unbanCommand.setTabCompleter(unbanExecutor);

        SuspectService suspectService =
                new SuspectService(plugin);

        suspectDetector =
                new SuspectDetectionListener(suspectService);

        advancedDetector =
                new AdvancedAntiCheatListener(suspectService);

        SuspectMenuController suspectMenu =
                new SuspectMenuController(
                        plugin,
                        suspectService,
                        roles
                );

        Bukkit.getPluginManager().registerEvents(
                suspectDetector,
                plugin
        );

        Bukkit.getPluginManager().registerEvents(
                advancedDetector,
                plugin
        );

        Bukkit.getPluginManager().registerEvents(
                suspectMenu,
                plugin
        );

        SuspectCommand suspectExecutor = new SuspectCommand(
                plugin,
                roles,
                suspectService,
                suspectDetector,
                suspectMenu
        );

        PluginCommand suspectCommand = requireCommand(
                plugin,
                "sus"
        );

        suspectCommand.setExecutor(suspectExecutor);
        suspectCommand.setTabCompleter(suspectExecutor);
    }

    private PluginCommand requireCommand(
            PSCore plugin,
            String name
    ) {
        PluginCommand command =
                plugin.getCommand(name);

        if (command == null) {
            throw new IllegalStateException(
                    "Command '" + name
                            + "' is missing from plugin.yml."
            );
        }

        return command;
    }

    @Override
    public void disable() {
        if (suspectDetector != null) {
            suspectDetector.resetSamples();
            suspectDetector = null;
        }

        if (advancedDetector != null) {
            advancedDetector.resetSamples();
            advancedDetector = null;
        }
    }
        }
