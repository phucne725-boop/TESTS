package vn.phuc.pscore.teleport;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class TpahereCommand
        implements CommandExecutor, TabCompleter {

    private final TeleportRequestManager requestManager;

    public TpahereCommand(
            TeleportRequestManager requestManager
    ) {
        this.requestManager = requestManager;
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        if (!(sender instanceof Player requester)) {
            sender.sendMessage(
                    "Lệnh này chỉ dành cho người chơi."
            );
            return true;
        }

        if (args.length != 1) {
            requester.sendMessage(
                    "§eSử dụng: /tpahere <người chơi>"
            );
            return true;
        }

        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null) {
            requester.sendMessage(
                    "§cKhông tìm thấy người chơi đang trực tuyến: §f"
                            + args[0]
            );
            return true;
        }

        requestManager.sendHereRequest(requester, target);
        return true;
    }

    @Override
    public List<String> onTabComplete(
            CommandSender sender,
            Command command,
            String alias,
            String[] args
    ) {
        if (args.length != 1) {
            return List.of();
        }

        String prefix = args[0].toLowerCase(Locale.ROOT);
        List<String> names = new ArrayList<>();

        for (Player player : Bukkit.getOnlinePlayers()) {
            if (sender instanceof Player requester
                    && requester.getUniqueId().equals(
                            player.getUniqueId()
                    )) {
                continue;
            }

            if (player.getName().toLowerCase(Locale.ROOT)
                    .startsWith(prefix)) {
                names.add(player.getName());
            }
        }

        return names;
    }
        }
