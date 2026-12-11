package vn.phuc.pscore.staff;

import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.role.RoleDisplayService;

import java.util.List;
import java.util.Objects;

/** Registers staff commands, Owner-only Staff Mode and one-hit damage override. */
public final class StaffFeatureModule implements PSCore.FeatureModule {

    private StaffModeService staffModeService;
    private StaffDamageService damageService;
    private GhostStateService ghostStateService;

    @Override
    public void enable(PSCore plugin) {
        Objects.requireNonNull(plugin, "plugin");

        RoleDisplayService roles =
                plugin.requireFeature(RoleDisplayService.class);

        staffModeService = new StaffModeService(roles);
        StaffModeAccess.bind(staffModeService);

        Bukkit.getPluginManager().registerEvents(
                staffModeService,
                plugin
        );

        damageService = new StaffDamageService();

        Bukkit.getPluginManager().registerEvents(
                damageService,
                plugin
        );

        ghostStateService = new GhostStateService(plugin);

        Bukkit.getPluginManager().registerEvents(
                ghostStateService,
                plugin
        );

        register(
                plugin,
                "staffon",
                new StaffModeCommand(
                        plugin,
                        staffModeService,
                        damageService,
                        ghostStateService,
                        true
                )
        );

        register(
                plugin,
                "staffoff",
                new StaffModeCommand(
                        plugin,
                        staffModeService,
                        damageService,
                        ghostStateService,
                        false
                )
        );

        register(
                plugin,
                "announce",
                new AnnounceCommand(roles)
        );

        register(
                plugin,
                "invsee",
                new InvseeCommand(roles)
        );

        StaffTeleportCommand teleportCommand =
                new StaffTeleportCommand(roles);

        register(plugin, "tp", teleportCommand);
        register(plugin, "tphere", teleportCommand);
        register(plugin, "stafftp", teleportCommand);
        register(plugin, "stafftphere", teleportCommand);

        register(
                plugin,
                "ghost",
                new GhostCommand(plugin, roles, ghostStateService)
        );

        register(
                plugin,
                "unghosts",
                new GhostCommand(plugin, roles, ghostStateService)
        );

        StaffDamageCommand damageCommand =
                new StaffDamageCommand(roles, damageService);

        PluginCommand damage = requireCommand(plugin, "damage");

        damage.setExecutor((sender, command, label, args) -> {
            damageCommand.execute(sender, args);
            return true;
        });

        damage.setTabCompleter(
                (sender, command, alias, args) ->
                        List.copyOf(damageCommand.suggest(args))
        );

        plugin.getLogger().info(
                "Staff commands enabled: Owner Staff Mode, administrative teleport, Ghost and one-hit damage."
        );
    }

    /**
     * Shared access check for staff commands.
     * Console is trusted; players need either the relevant delegated
     * permission or the Admin/Owner role.
     */
    public static boolean hasAccess(
            org.bukkit.command.CommandSender sender,
            RoleDisplayService roles,
            String permission
    ) {
        Objects.requireNonNull(sender, "sender");
        Objects.requireNonNull(roles, "roles");
        Objects.requireNonNull(permission, "permission");

        return !(sender instanceof org.bukkit.entity.Player)
                || roles.isAdmin(sender)
                || sender.hasPermission(permission);
    }

    private void register(
            PSCore plugin,
            String name,
            org.bukkit.command.CommandExecutor executor
    ) {
        PluginCommand command = requireCommand(plugin, name);

        command.setExecutor(executor);

        if (executor instanceof org.bukkit.command.TabCompleter completer) {
            command.setTabCompleter(completer);
        }
    }

    private PluginCommand requireCommand(
            PSCore plugin,
            String name
    ) {
        PluginCommand command = plugin.getCommand(name);

        if (command == null) {
            throw new IllegalStateException(
                    "Command '" + name + "' is missing from plugin.yml."
            );
        }

        return command;
    }

    @Override
    public void disable() {
        if (damageService != null) {
            damageService.clearAll();
            damageService = null;
        }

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
