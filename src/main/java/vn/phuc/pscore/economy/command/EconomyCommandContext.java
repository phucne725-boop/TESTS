package vn.phuc.pscore.economy.command;

import org.bukkit.plugin.java.JavaPlugin;
import vn.phuc.pscore.economy.EconomyService;
import vn.phuc.pscore.stats.StatisticsService;

import java.util.Objects;

public final class EconomyCommandContext {

    private final JavaPlugin plugin;
    private final EconomyService economy;
    private final StatisticsService statistics;

    public EconomyCommandContext(
            JavaPlugin plugin,
            EconomyService economy,
            StatisticsService statistics
    ) {
        this.plugin = Objects.requireNonNull(plugin);
        this.economy = Objects.requireNonNull(economy);
        this.statistics = Objects.requireNonNull(statistics);
    }

    public JavaPlugin getPlugin() {
        return plugin;
    }

    public EconomyService getEconomy() {
        return economy;
    }

    public StatisticsService getStatistics() {
        return statistics;
    }
}
