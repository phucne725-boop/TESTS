package vn.phuc.pscore.shop.command;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import vn.phuc.pscore.shop.menu.ShopMenuController;

import java.util.Objects;

public final class ShopCommand implements CommandExecutor {

    private final ShopMenuController controller;

    public ShopCommand(ShopMenuController controller) {
        this.controller = Objects.requireNonNull(controller);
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

        controller.open(player);
        return true;
    }
}
