package vn.phuc.pscore.staff;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import vn.phuc.pscore.role.RoleDisplayService;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** Opens the online target's inventory for an authorized staff member. */
public final class InvseeCommand implements CommandExecutor, TabCompleter {

    private final RoleDisplayService roles;

    public InvseeCommand(RoleDisplayService roles) {
        this.roles = Objects.requireNonNull(roles);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command,
                             String label, String[] args) {
        if (!(sender instanceof Player viewer)) {
            sender.sendMessage("§cLệnh này chỉ dành cho người chơi.");
            return true;
        }
        if (!StaffFeatureModule.hasAccess(sender, roles, "pscore.staff.invsee")) {
            sender.sendMessage("§cBạn không có quyền sử dụng lệnh này.");
            return true;
        }
        if (args.length != 1) {
            sender.sendMessage("§eSử dụng: /invsee <người chơi>");
            return true;
        }
        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null) {
            sender.sendMessage("§cNgười chơi này không trực tuyến.");
            return true;
        }
        if (target.equals(viewer)) {
            sender.sendMessage("§cBạn có thể xem túi đồ của mình bằng phím mở túi đồ.");
            return true;
        }
        viewer.openInventory(target.getInventory());
        sender.sendMessage("§aĐang xem túi đồ của §f" + target.getName() + "§a.");
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command,
                                      String alias, String[] args) {
        if (!(sender instanceof Player)
                || !StaffFeatureModule.hasAccess(sender, roles, "pscore.staff.invsee")
                || args.length != 1) {
            return List.of();
        }
        String prefix = args[0].toLowerCase(Locale.ROOT);
        List<String> matches = new ArrayList<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) {
                matches.add(player.getName());
            }
        }
        return matches;
    }
}
