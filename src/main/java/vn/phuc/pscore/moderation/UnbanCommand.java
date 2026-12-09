package vn.phuc.pscore.moderation;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import vn.phuc.pscore.role.RoleDisplayService;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/** Implements /unban <player-or-uuid>. */
public final class UnbanCommand implements CommandExecutor, TabCompleter {

    private final RoleDisplayService roles;
    private final BanService bans;

    public UnbanCommand(
            RoleDisplayService roles,
            BanService bans
    ) {
        this.roles = roles;
        this.bans = bans;
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        if (!roles.canBan(sender)) {
            sender.sendMessage(
                    "§cBạn không có quyền sử dụng /unban."
            );
            return true;
        }

        if (args.length != 1) {
            sender.sendMessage(
                    "§eSử dụng: /unban <người chơi|UUID>"
            );
            return true;
        }

        Optional<PlayerBan> removed;

        try {
            removed = resolveAndUnban(args[0]);
        } catch (RuntimeException exception) {
            sender.sendMessage(
                    "§cKhông thể gỡ ban lúc này. Hãy kiểm tra console."
            );

            Bukkit.getLogger().warning(
                    "Could not unban " + args[0] + ": "
                            + exception.getMessage()
            );

            return true;
        }

        if (removed.isEmpty()) {
            sender.sendMessage(
                    "§eKhông tìm thấy bản ghi ban cho §f"
                            + args[0] + "§e."
            );
            return true;
        }

        PlayerBan ban = removed.get();

        sender.sendMessage(
                "§aĐã gỡ ban cho §f" + ban.playerName() + "§a."
        );

        Player online = Bukkit.getPlayer(ban.playerId());

        if (online != null && online.isOnline()) {
            online.sendMessage(
                    "§aLệnh cấm khỏi PS-SMP của bạn đã được gỡ."
            );
        }

        return true;
    }

    private Optional<PlayerBan> resolveAndUnban(String input) {
        try {
            return bans.unban(UUID.fromString(input));
        } catch (IllegalArgumentException ignored) {
            // Input is a player name, not a UUID.
        }

        Player online = Bukkit.getPlayerExact(input);

        if (online != null) {
            Optional<PlayerBan> byUuid =
                    bans.unban(online.getUniqueId());

            if (byUuid.isPresent()) {
                return byUuid;
            }
        }

        Optional<PlayerBan> byStoredName = bans.unbanByName(input);

        if (byStoredName.isPresent()) {
            return byStoredName;
        }

        OfflinePlayer offline = Bukkit.getOfflinePlayer(input);

        if (offline.hasPlayedBefore()) {
            return bans.unban(offline.getUniqueId());
        }

        return Optional.empty();
    }

    @Override
    public List<String> onTabComplete(
            CommandSender sender,
            Command command,
            String alias,
            String[] args
    ) {
        if (!roles.canBan(sender) || args.length != 1) {
            return List.of();
        }

        String prefix = args[0].toLowerCase(Locale.ROOT);
        List<String> suggestions = new ArrayList<>();

        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getName().toLowerCase(Locale.ROOT)
                    .startsWith(prefix)) {
                suggestions.add(player.getName());
            }
        }

        return suggestions;
    }
        }
