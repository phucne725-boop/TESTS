package vn.phuc.pscore.staff;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.role.RoleDisplayService;

import java.util.Objects;

/** Registers staff commands and Owner-only Staff Mode. */
public final class StaffFeatureModule implements PSCore.FeatureModule {

    private StaffModeService staffModeService;

    @Override
    public void enable(PSCore plugin) {
        Objects.requireNonNull(plugin, "plugin");
        RoleDisplayService roles = plugin.requireFeature(RoleDisplayService.class);

        staffModeService = new StaffModeService(roles);
        StaffModeAccess.bind(staffModeService);
        Bukkit.getPluginManager().registerEvents(staffModeService, plugin);

        register(plugin, "staffon", new StaffModeCommand(plugin, staffModeService, true));
        register(plugin, "staffoff", new StaffModeCommand(plugin, staffModeService, false));
        register(plugin, "announce", new AnnounceCommand(roles));
        register(plugin, "invsee", new InvseeCommand(roles));

        plugin.getLogger().info("Staff commands and Owner-only Staff Mode enabled.");
    }

    /** Admin/Owner have staff powers; other roles need the specific permission. */
    static boolean hasAccess(
            CommandSender sender,
            RoleDisplayService roles,
            String permission
    ) {
        if (!(sender instanceof Player player)) {
            return true;
        }
        return roles.isAdmin(player) || player.hasPermission(permission);
    }

    private void register(
            PSCore plugin,
            String name,
            org.bukkit.command.CommandExecutor executor
    ) {
        PluginCommand command = plugin.getCommand(name);
        if (command == null) {
            throw new IllegalStateException("Command '" + name + "' is missing from plugin.yml.");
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
