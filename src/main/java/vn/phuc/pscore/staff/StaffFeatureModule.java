package vn.phuc.pscore.staff;

import org.bukkit.command.PluginCommand;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.role.RoleDisplayService;

/** Registers the common staff commands. */
public final class StaffFeatureModule implements PSCore.FeatureModule {

    @Override
    public void enable(PSCore plugin) {
        RoleDisplayService roles = plugin.requireFeature(RoleDisplayService.class);
        register(plugin, "announce", new AnnounceCommand(roles));
        register(plugin, "invsee", new InvseeCommand(roles));
        plugin.getLogger().info("Staff commands enabled.");
    }

    static boolean hasAccess(CommandSender sender, RoleDisplayService roles, String permission) {
        if (!(sender instanceof Player player)) {
            return true;
        }
        if (player.isOp() || player.hasPermission("pscore.admin")
                || player.hasPermission(permission)) {
            return true;
        }
        return roles.getRole(player)
                .map(role -> role.id().equalsIgnoreCase("admin"))
                .orElse(false);
    }

    private void register(PSCore plugin, String name,
                          org.bukkit.command.CommandExecutor executor) {
        PluginCommand command = plugin.getCommand(name);
        if (command == null) {
            throw new IllegalStateException("Command '" + name + "' is missing from plugin.yml.");
        }
        command.setExecutor(executor);
        if (executor instanceof org.bukkit.command.TabCompleter completer) {
            command.setTabCompleter(completer);
        }
    }
}
