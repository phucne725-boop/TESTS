package vn.phuc.pscore.teleport;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public final class TpAutoCommand implements CommandExecutor {

    private final TeleportRequestManager requestManager;

    public TpAutoCommand(TeleportRequestManager requestManager) {
        this.requestManager = requestManager;
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(
                    "Lệnh này chỉ dành cho người chơi."
            );
            return true;
        }

        if (args.length != 0) {
            player.sendMessage("§eSử dụng: /tpauto");
            return true;
        }

        boolean enabled = requestManager.toggleAutoAccept(player);

        if (enabled) {
            player.sendMessage(
                    "§aĐã bật tự động chấp nhận yêu cầu TPA."
            );
        } else {
            player.sendMessage(
                    "§eĐã tắt tự động chấp nhận yêu cầu TPA."
            );
        }

        return true;
    }
}
