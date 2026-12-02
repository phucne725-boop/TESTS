package vn.phuc.pscore.tool;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public final class SpecialToolCommand implements CommandExecutor {

    private final SpecialToolMenuController menu;

    public SpecialToolCommand(SpecialToolMenuController menu) {
        this.menu = menu;
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Lệnh này chỉ dành cho người chơi.");
            return true;
        }

        menu.open(player);
        return true;
    }
}
