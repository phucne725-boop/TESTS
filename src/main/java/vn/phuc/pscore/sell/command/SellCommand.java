package vn.phuc.pscore.sell.command;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import vn.phuc.pscore.sell.menu.SellMenuController;

import java.util.Objects;

public final class SellCommand implements CommandExecutor {

    private final SellMenuController menu;

    public SellCommand(SellMenuController menu) {
        this.menu = Objects.requireNonNull(menu);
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
            player.sendMessage("§cCách dùng: /sell");
            return true;
        }

        menu.open(player);
        return true;
    }
}
