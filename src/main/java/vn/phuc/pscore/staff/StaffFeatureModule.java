package vn.phuc.pscore.staff;

import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.role.RoleDisplayService;

import java.util.Objects;

/** Registers staff commands, Owner-only Staff Mode and role-gated staff utilities. */
public final class StaffFeatureModule implements PSCore.FeatureModule {

    private StaffModeService staffModeService;
    private GhostStateService ghostStateService;

    @Override
    public void enable(PSCore plugin) {
        Objects.requireNonNull(plugin, "plugin");
        RoleDisplayService roles = plugin.requireFeature(RoleDisplayService.class);

        staffModeService = new StaffModeService(roles);
        StaffModeAccess.bind(staffModeService);
        Bukkit.getPluginManager().registerEvents(staffModeService, plugin);

        ghostStateService = new GhostStateService();
        Bukkit.getPluginManager().registerEvents(ghostStateService, plugin);

        register(plugin, "staffon", new StaffModeCommand(plugin, staffModeService, true));
        register(plugin, "staffoff", new StaffModeCommand(plugin, staffModeService, false));
        register(plugin, "announce", new AnnounceCommand(roles));
        register(plugin, "invsee", new InvseeCommand(roles));

        StaffTeleportCommand teleportCommand = new StaffTeleportCommand(roles);
        plugin.registerCommand("tp", "Dịch chuyển quản trị đến người chơi.", new BasicCommand() {
            @Override
            public void execute(CommandSourceStack source, String[] args) {
                teleportCommand.execute("tp", source.getSender(), args);
            }

            @Override
            public java.util.Collection<String> suggest(
                    CommandSourceStack source,
                    String[] args
            ) {
                return teleportCommand.suggest("tp", source.getSender(), args);
            }
        });
        register(plugin, "tphere", teleportCommand);
        register(plugin, "stafftp", teleportCommand);
        register(plugin, "stafftphere", teleportCommand);
        register(plugin, "ghost", new GhostCommand(plugin, roles, ghostStateService));
        register(plugin, "unghosts", new GhostCommand(plugin, roles, ghostStateService));

        plugin.getLogger().info(
                "Staff commands enabled: Owner Staff Mode, administrative teleport and Ghost."
        );
    }

    /** Admin/Owner have staff powers; other roles need the explicit permission. */
    static boolean hasAccess(
            CommandSender sender,
            RoleDisplayService roles,
            String permission
    ) {
        if (!(sender instanceof org.bukkit.entity.Player player)) {
            return true;
        }
        return roles.isAdmin(player) || player.hasPermission(permission);
    }

    private void register(
            PSCore plugin,
            String name,
            org.bukkit.command.CommandExecutor executor
    ) {
        org.bukkit.command.PluginCommand command = plugin.getCommand(name);
        if (command == null) {
            throw new IllegalStateException(
                    "Command '" + name + "' is missing from plugin.yml."
            );
        }
        command.setExecutor(executor);
        if (executor instanceof org.bukkit.command.TabCompleter completer) {
            command.setTabCompleter(completer);
        }
    }

    @Override
    public void disable() {
        if (ghostStateService != null) {
            ghostStateService.restoreAll();
            ghostStateService = null;
        }
        if (staffModeService != null) {
            StaffModeAccess.unbind(staffModeService);
            staffModeService.clear();
            staffModeService = null;
        }
    }
}
