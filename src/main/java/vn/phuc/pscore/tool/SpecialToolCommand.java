package vn.phuc.pscore.tool;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import vn.phuc.pscore.role.RoleDisplayService;

import java.util.Objects;

/** /toolshop is restricted to players with any active rank. */
public final class SpecialToolCommand implements CommandExecutor {

    private final SpecialToolMenuController menu;
    private final RoleDisplayService roles;

    public SpecialToolCommand(
            SpecialToolMenuController menu,
            RoleDisplayService roles
    ) {
        this.menu = Objects.requireNonNull(menu, "menu");
        this.roles = Objects.requireNonNull(roles, "roles");
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("§cLệnh này chỉ dành cho người chơi.");
            return true;
        }
        if (args.length != 0) {
            player.sendMessage("§eSử dụng: /toolshop");
            return true;
        }
        if (!roles.hasAnyRole(player)) {
            player.sendMessage("§cChỉ người chơi có rank mới được mở /toolshop.");
            return true;
        }
        menu.open(player);
        return true;
    }
}
