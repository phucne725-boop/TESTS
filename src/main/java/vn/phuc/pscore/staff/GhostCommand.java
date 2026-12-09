package vn.phuc.pscore.staff;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import vn.phuc.pscore.role.RoleDefinition;
import vn.phuc.pscore.role.RoleDisplayService;
import vn.phuc.pscore.sound.SoundCue;
import vn.phuc.pscore.PSCore;

import java.util.Locale;
import java.util.Objects;

/** /ghost and /unghosts are restricted to Admin/Owner and Spectator ranks. */
public final class GhostCommand implements CommandExecutor {

    private final PSCore plugin;
    private final RoleDisplayService roles;
    private final GhostStateService ghosts;

    public GhostCommand(
            PSCore plugin,
            RoleDisplayService roles,
            GhostStateService ghosts
    ) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.roles = Objects.requireNonNull(roles, "roles");
        this.ghosts = Objects.requireNonNull(ghosts, "ghosts");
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
            player.sendMessage("§eSử dụng: /" + command.getName().toLowerCase(Locale.ROOT));
            return true;
        }

        String name = command.getName().toLowerCase(Locale.ROOT);
        if (name.equals("unghosts")) {
            if (!ghosts.exit(player)) {
                player.sendMessage("§eBạn hiện không ở chế độ Ghost.");
                return true;
            }
            player.sendMessage("§aĐã thoát chế độ Ghost và khôi phục chế độ chơi trước đó.");
            plugin.getSoundService().play(player, SoundCue.SUCCESS);
            return true;
        }

        if (!canUseGhost(player)) {
            player.sendMessage("§cChỉ Owner, Admin hoặc Spectator mới được dùng /ghost.");
            return true;
        }
        if (!roles.isOwner(player) && !StaffModeAccess.isGlobalModeEnabled()) {
            player.sendMessage("§cStaff Mode đang tắt. Owner cần bật /staffon trước.");
            return true;
        }
        if (!ghosts.enter(player)) {
            player.sendMessage("§eChế độ Ghost của bạn đang bật.");
            return true;
        }

        player.sendMessage("§bBạn đã vào chế độ Ghost. Dùng /unghosts để quay lại.");
        plugin.getSoundService().play(player, SoundCue.SUCCESS);
        return true;
    }

    private boolean canUseGhost(Player player) {
        if (roles.isAdmin(player)) {
            return true;
        }
        RoleDefinition role = roles.getRole(player).orElse(null);
        return role != null && role.id().equalsIgnoreCase("spectator");
    }
}
