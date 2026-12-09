package vn.phuc.pscore.moderation;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import vn.phuc.pscore.role.RoleDefinition;
import vn.phuc.pscore.role.RoleDisplayService;
import vn.phuc.pscore.staff.OwnerIdentityService;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Implements /ban <player> <duration|vv> <reason>. */
public final class BanCommand {

    private static final Pattern DURATION =
            Pattern.compile("([1-9][0-9]*)(m|h|d|w)");

    private final RoleDisplayService roles;
    private final BanService bans;

    public BanCommand(RoleDisplayService roles, BanService bans) {
        this.roles = Objects.requireNonNull(roles, "roles");
        this.bans = Objects.requireNonNull(bans, "bans");
    }

    public void execute(CommandSender sender, String[] args) {
        if (!roles.canBan(sender)) {
            sender.sendMessage("§cBạn không có quyền sử dụng /ban.");
            return;
        }

        if (args.length < 3) {
            sender.sendMessage(
                    "§eSử dụng: /ban <người chơi> <thời hạn|vv> <lý do>"
            );
            sender.sendMessage(
                    "§7Ví dụ: /ban Steve 7d Xray | /ban Steve vv Hack"
            );
            return;
        }

        OfflinePlayer target = resolveTarget(args[0]);
        if (target == null) {
            sender.sendMessage(
                    "§cKhông tìm thấy người chơi đã từng vào server: §f"
                            + args[0]
            );
            return;
        }

        UUID targetId = target.getUniqueId();
        if (target.isOp() || OwnerIdentityService.isOwner(targetId)) {
            sender.sendMessage("§cKhông thể ban Owner hoặc tài khoản OP.");
            return;
        }

        RoleDefinition targetRole = roles.getRole(target).orElse(null);
        if (targetRole != null
                && targetRole.id().equalsIgnoreCase("admin")
                && sender instanceof Player
                && !roles.isOwner(sender)) {
            sender.sendMessage(
                    "§cChỉ Owner mới được ban người có role Admin."
            );
            return;
        }

        Long expiry;
        try {
            expiry = parseExpiry(args[1]);
        } catch (RuntimeException exception) {
            sender.sendMessage(
                    "§cThời hạn không hợp lệ. Dùng 30m, 2h, 7d, 2w hoặc vv."
            );
            return;
        }

        String reason = String.join(
                " ",
                java.util.Arrays.copyOfRange(args, 2, args.length)
        ).trim();

        if (reason.isBlank()) {
            sender.sendMessage("§cBạn phải nhập lý do ban.");
            return;
        }

        if (reason.length() > 240) {
            sender.sendMessage("§cLý do ban tối đa 240 ký tự.");
            return;
        }

        UUID actorId = sender instanceof Player player
                ? player.getUniqueId()
                : null;

        String actorName = sender.getName();
        String targetName = target.getName() == null
                ? args[0]
                : target.getName();

        PlayerBan ban = new PlayerBan(
                targetId,
                targetName,
                actorId,
                actorName,
                reason,
                System.currentTimeMillis(),
                expiry
        );

        try {
            bans.ban(ban);

            String time = expiry == null
                    ? "vĩnh viễn"
                    : "đến " + Instant.ofEpochMilli(expiry);

            sender.sendMessage(
                    "§aĐã ban §f" + targetName
                            + " §a(" + time + "). Lý do: §f" + reason
            );
        } catch (RuntimeException exception) {
            sender.sendMessage(
                    "§cKhông thể lưu lệnh ban. Hãy kiểm tra console."
            );
            Bukkit.getLogger().warning(
                    "Could not ban " + targetName + ": "
                            + exception.getMessage()
            );
        }
    }

    public List<String> suggest(CommandSender sender, String[] args) {
        if (!roles.canBan(sender)) {
            return List.of();
        }

        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            List<String> names = new ArrayList<>();

            for (Player player : Bukkit.getOnlinePlayers()) {
                if (!player.isOp()
                        && player.getName().toLowerCase(Locale.ROOT)
                        .startsWith(prefix)) {
                    names.add(player.getName());
                }
            }

            return names;
        }

        if (args.length == 2) {
            return List.of(
                    "30m", "2h", "7d", "14d", "30d", "2w", "vv"
            ).stream()
                    .filter(value -> value.startsWith(
                            args[1].toLowerCase(Locale.ROOT)
                    ))
                    .toList();
        }

        return List.of();
    }

    private OfflinePlayer resolveTarget(String name) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) {
            return online;
        }

        OfflinePlayer offline = Bukkit.getOfflinePlayer(name);
        return offline.hasPlayedBefore() ? offline : null;
    }

    private Long parseExpiry(String raw) {
        String value = raw.toLowerCase(Locale.ROOT);

        if (value.equals("vv")) {
            return null;
        }

        Matcher matcher = DURATION.matcher(value);
        if (!matcher.matches()) {
            throw new IllegalArgumentException("Invalid duration.");
        }

        long amount;
        try {
            amount = Long.parseLong(matcher.group(1));
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException(
                    "Duration is too large.",
                    exception
            );
        }

        long multiplier = switch (matcher.group(2)) {
            case "m" -> 60L;
            case "h" -> 3_600L;
            case "d" -> 86_400L;
            case "w" -> 604_800L;
            default -> throw new IllegalArgumentException("Invalid unit.");
        };

        long seconds = Math.multiplyExact(amount, multiplier);
        return Math.addExact(
                System.currentTimeMillis(),
                Math.multiplyExact(seconds, 1_000L)
        );
    }
          }
