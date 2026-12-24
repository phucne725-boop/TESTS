package vn.phuc.pscore.economy.command;

import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;

import java.util.Objects;

public final class EconomyCommandRegistrar {

    private final EconomyCommandContext context;

    public EconomyCommandRegistrar(EconomyCommandContext context) {
        this.context = Objects.requireNonNull(context);
    }

    public void register() {
        registerCommand("bal", new BalanceCommand(context));
        registerCommand("pay", new PayCommand(context));
        BalanceTopCommand baltop = new BalanceTopCommand(context);
        registerCommand("baltop", baltop);
        Bukkit.getPluginManager().registerEvents(baltop, context.getPlugin());
        registerCommand("stats", new StatsCommand(context));
    }

    private void registerCommand(
            String name,
            EconomyCommandBase executor
    ) {
        PluginCommand command =
                context.getPlugin().getCommand(name);

        if (command == null) {
            throw new IllegalStateException(
                    "Command '" + name
                            + "' is missing from plugin.yml."
            );
        }

        command.setExecutor(executor);
    }
}
