package vn.phuc.pscore.economy.command;

import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;

public abstract class EconomyCommandBase implements CommandExecutor {

    protected final EconomyCommandContext context;

    protected EconomyCommandBase(EconomyCommandContext context) {
        this.context = context;
    }

    protected void message(CommandSender sender, String text) {
        sender.sendMessage(ChatColor.translateAlternateColorCodes(
                '&',
                "&8[&aPS-SMP&8] &f" + text
        ));
    }

    protected void error(CommandSender sender, String text) {
        sender.sendMessage(ChatColor.translateAlternateColorCodes(
                '&',
                "&8[&aPS-SMP&8] &c" + text
        ));
    }

    protected void usage(CommandSender sender, String text) {
        error(sender, "Cách dùng: " + text);
    }

    @Override
    public abstract boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    );
}
