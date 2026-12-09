package vn.phuc.pscore.moderation;

import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import org.bukkit.Bukkit;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.role.RoleDisplayService;

import java.util.Collection;

/** Enables persistent bans and the non-punitive /sus review system. */
public final class ModerationFeatureModule
        implements PSCore.FeatureModule {

    private SuspectDetectionListener suspectDetector;

    @Override
    public void enable(PSCore plugin) {
        RoleDisplayService roles =
                plugin.requireFeature(RoleDisplayService.class);

        PlayerBanRepository repository =
                new PlayerBanRepository(plugin.getDatabaseManager());

        BanService banService = new BanService(plugin, repository);
        Bukkit.getPluginManager().registerEvents(banService, plugin);

        BanCommand banCommand = new BanCommand(roles, banService);

        plugin.registerCommand(
                "ban",
                "Cấm người chơi theo thời hạn và lý do.",
                new BasicCommand() {
                    @Override
                    public void execute(
                            CommandSourceStack source,
                            String[] args
                    ) {
                        banCommand.execute(source.getSender(), args);
                    }

                    @Override
                    public Collection<String> suggest(
                            CommandSourceStack source,
                            String[] args
                    ) {
                        return banCommand.suggest(source.getSender(), args);
                    }
                }
        );

        SuspectService suspectService = new SuspectService(plugin);
        suspectDetector =
                new SuspectDetectionListener(suspectService);

        SuspectMenuController suspectMenu =
                new SuspectMenuController(plugin, suspectService);

        Bukkit.getPluginManager().registerEvents(
                suspectDetector,
                plugin
        );

        Bukkit.getPluginManager().registerEvents(
                suspectMenu,
                plugin
        );

        org.bukkit.command.PluginCommand suspectCommand =
                plugin.getCommand("sus");

        if (suspectCommand == null) {
            throw new IllegalStateException(
                    "Command 'sus' is missing from plugin.yml."
            );
        }

        SuspectCommand suspectExecutor = new SuspectCommand(
                plugin,
                roles,
                suspectService,
                suspectDetector,
                suspectMenu
        );

        suspectCommand.setExecutor(suspectExecutor);
        suspectCommand.setTabCompleter(suspectExecutor);
    }

    @Override
    public void disable() {
        if (suspectDetector != null) {
            suspectDetector.resetSamples();
            suspectDetector = null;
        }
    }
        }
