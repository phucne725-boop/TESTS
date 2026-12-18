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

/** Handles PS-SMP administrative teleport commands. */
public final class StaffTeleportCommand
        implements CommandExecutor, TabCompleter {

    private final RoleDisplayService roles;

    public StaffTeleportCommand(RoleDisplayService roles) {
        this.roles = Objects.requireNonNull(roles, "roles");
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        execute(command.getName(), sender, args);
        return true;
    }

    /** Shared execution path for /tp, /tphere, /stafftp and /stafftphere. */
    public void execute(
            String route,
            CommandSender sender,
            String[] args
    ) {
        String name = route.toLowerCase(Locale.ROOT);

        boolean bringTarget = name.equals("tphere")
                || name.equals("stafftphere");

        boolean staffRoute = name.equals("stafftp")
                || name.equals("stafftphere");

        if (!(sender instanceof Player player)) {
            sender.sendMessage("§cLệnh này chỉ dành cho người chơi.");
            return;
        }

        if (staffRoute && !roles.canUseStaffTeleport(player)) {
            player.sendMessage(
                    "§cBạn không có quyền sử dụng lệnh dịch chuyển Staff."
            );
            return;
        }

        if (!staffRoute && !roles.isAdmin(player)) {
            player.sendMessage(
                    "§cBạn không có quyền sử dụng /" + name + "."
            );
            return;
        }

        if (staffRoute
                && !roles.isOwner(player)
                && !StaffModeAccess.isGlobalModeEnabled()) {
            player.sendMessage(
                    "§cStaff Mode đang tắt. Owner cần bật /staffon trước."
            );
            return;
        }

        if (args.length != 1) {
            player.sendMessage(
                    "§eSử dụng: /" + name + " <người chơi>"
            );
            return;
        }

        Player target = Bukkit.getPlayerExact(args[0]);

        if (target == null) {
            player.sendMessage(
                    "§cNgười chơi này không trực tuyến."
            );
            return;
        }

        if (bringTarget
                && roles.isOwner(target)
                && !roles.isOwner(player)) {
            player.sendMessage(
                    "§cBạn không thể kéo Owner khỏi vị trí hiện tại."
            );
            return;
        }

        /*
         * /tphere must not teleport the target immediately.
         * It sends a regular /tpahere invitation that the target must accept.
         *
         * /stafftphere remains an immediate staff-only teleport tool.
         */
        if (name.equals("tphere")) {
            boolean dispatched = Bukkit.dispatchCommand(
                    player,
                    "tpahere " + target.getName()
            );

            if (!dispatched) {
                player.sendMessage(
                        "§cKhông thể gửi lời mời dịch chuyển."
                );
            }
            return;
        }

        boolean success = bringTarget
                ? target.teleport(player.getLocation())
                : player.teleport(target.getLocation());

        if (!success) {
            player.sendMessage(
                    "§cKhông thể thực hiện dịch chuyển."
            );
            return;
        }

        if (bringTarget) {
            player.sendMessage(
                    "§aĐã đưa §f" + target.getName()
                            + " §ađến vị trí của bạn."
            );

            target.sendMessage(
                    "§eBạn đã được dịch chuyển đến §f"
                            + player.getName() + "§e."
            );
        } else {
            player.sendMessage(
                    "§aĐã dịch chuyển đến §f"
                            + target.getName() + "§a."
            );
        }
    }

    @Override
    public List<String> onTabComplete(
            CommandSender sender,
            Command command,
            String alias,
            String[] args
    ) {
        return suggest(command.getName(), sender, args);
    }

    public List<String> suggest(
            String route,
            CommandSender sender,
            String[] args
    ) {
        String name = route.toLowerCase(Locale.ROOT);

        boolean staffRoute = name.equals("stafftp")
                || name.equals("stafftphere");

        if (!(sender instanceof Player player)
                || args.length != 1
                || (staffRoute
                ? !roles.canUseStaffTeleport(player)
                : !roles.isAdmin(player))) {
            return List.of();
        }

        String prefix = args[0].toLowerCase(Locale.ROOT);
        List<String> matches = new ArrayList<>();

        for (Player online : Bukkit.getOnlinePlayers()) {
            if (online.getName()
                    .toLowerCase(Locale.ROOT)
                    .startsWith(prefix)) {
                matches.add(online.getName());
            }
        }

        return matches;
    }
        }
