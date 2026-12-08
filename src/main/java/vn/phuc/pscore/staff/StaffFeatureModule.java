package vn.phuc.pscore.staff;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.role.RoleDisplayService;

import java.util.Objects;

/** Registers staff commands and manages the session-scoped Staff Mode. */
public final class StaffFeatureModule implements PSCore.FeatureModule {

    private StaffModeService staffModeService;

    @Override
    public void enable(PSCore plugin) {
        Objects.requireNonNull(plugin, "plugin");

        RoleDisplayService roles = plugin.requireFeature(
                RoleDisplayService.class
        );

        staffModeService = new StaffModeService(roles);
        StaffModeAccess.bind(staffModeService);
        Bukkit.getPluginManager().registerEvents(staffModeService, plugin);

        register(
                plugin,
                "staffon",
                new StaffModeCommand(plugin, staffModeService, true)
        );

        register(
                plugin,
                "staffoff",
                new StaffModeCommand(plugin, staffModeService, false)
        );

        register(plugin, "announce", new AnnounceCommand(roles));
        register(plugin, "invsee", new InvseeCommand(roles));

        plugin.getLogger().info(
                "Staff commands and Staff Mode enabled."
        );
    }

    static boolean hasAccess(
            CommandSender sender,
            RoleDisplayService roles,
            String permission
    ) {
        if (!(sender instanceof Player player)) {
            return true;
        }

        if (!StaffModeAccess.isEligible(player)) {
            sender.sendMessage(
                    "§cBạn không có quyền sử dụng lệnh Staff này."
            );
            return false;
        }

        if (!StaffModeAccess.isEnabled(player)) {
            sender.sendMessage(
                    "§cBạn cần bật Staff Mode bằng /staffon để sử dụng lệnh Staff."
            );
            return false;
        }

        if (player.isOp()
                || player.hasPermission("pscore.admin")
                || player.hasPermission(permission)) {
            return true;
        }

        return roles.getRole(player)
                .map(role -> role.id().equalsIgnoreCase("admin"))
                .orElse(false);
    }

    private void register(
            PSCore plugin,
            String name,
            org.bukkit.command.CommandExecutor executor
    ) {
        PluginCommand command = plugin.getCommand(name);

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
        if (staffModeService != null) {
            StaffModeAccess.unbind(staffModeService);
            staffModeService.clear();
            staffModeService = null;
        }
    }
}
