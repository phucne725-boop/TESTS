package vn.phuc.pscore.teleport;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public final class TpAcceptCommand implements CommandExecutor {

    private final TeleportRequestManager requestManager;

    public TpAcceptCommand(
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
        if (!(sender instanceof Player player)) {
            sender.sendMessage(
                    "Lệnh này chỉ dành cho người chơi."
            );
            return true;
        }

        if (args.length > 1) {
            player.sendMessage(
                    "§eSử dụng: /tpaccept [người chơi]"
            );
            return true;
        }

        requestManager.accept(
                player,
                args.length == 1 ? args[0] : null
        );

        return true;
    }
}
