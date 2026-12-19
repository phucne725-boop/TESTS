package vn.phuc.pscore.scoreboard;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.ScoreboardManager;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.cluster.ClusterFeatureModule;
import vn.phuc.pscore.cluster.ClusterId;
import vn.phuc.pscore.economy.MoneyFormatter;
import vn.phuc.pscore.role.RoleDefinition;
import vn.phuc.pscore.role.RoleDisplayService;
import vn.phuc.pscore.settings.SettingsMenuController;
import vn.phuc.pscore.stats.PlayerStatistics;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Renders each player's private PS-Smp sidebar. */
public final class ScoreboardRenderer {

    private static final String OBJECTIVE_NAME = "pscore";
    private static final int MAX_LINE_LENGTH = 40;
    private static final String SCOREBOARD_TITLE =
            ChatColor.AQUA + "PS-Smp ☺";

    private final PSCore plugin;
    private final RoleDisplayService roleDisplay;
    private final Map<UUID, Set<String>> previousEntries = new HashMap<>();

    public ScoreboardRenderer(PSCore plugin, RoleDisplayService roleDisplay) {
        this.plugin = plugin;
        this.roleDisplay = roleDisplay;
    }

    public void render(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }

        boolean globallyEnabled = plugin.getConfig().getBoolean(
                "scoreboard.enabled",
                true
        );
        if (!globallyEnabled) {
            ScoreboardManager manager = Bukkit.getScoreboardManager();
            if (manager != null) {
                player.setScoreboard(manager.getMainScoreboard());
                roleDisplay.refreshBoard(player);
            }
            previousEntries.remove(player.getUniqueId());
            return;
        }

        boolean personalRowsEnabled = isPersonalScoreboardEnabled(player);
        Scoreboard current = player.getScoreboard();
        Scoreboard board = ensurePrivateScoreboard(player);
        if (board != current) {
            roleDisplay.refreshBoard(player);
            board = player.getScoreboard();
            ScoreboardManager manager = Bukkit.getScoreboardManager();
            if (board == null
                    || (manager != null && board == manager.getMainScoreboard())) {
                board = ensurePrivateScoreboard(player);
            }
        }

        Objective objective = board.getObjective(OBJECTIVE_NAME);
        if (objective == null) {
            objective = board.registerNewObjective(
                    OBJECTIVE_NAME,
                    "dummy",
                    SCOREBOARD_TITLE
            );
        }
        objective.setDisplayName(SCOREBOARD_TITLE);
        objective.setDisplaySlot(DisplaySlot.SIDEBAR);

        List<ScoreboardLine> lines = buildLines(player, personalRowsEnabled);
        Set<String> oldEntries = previousEntries.getOrDefault(
                player.getUniqueId(),
                Set.of()
        );
        for (String entry : oldEntries) {
            board.resetScores(entry);
        }

        Set<String> newEntries = new HashSet<>();
        for (ScoreboardLine line : lines) {
            String entry = ScoreboardText.fitLine(
                    ScoreboardText.color(line.text()),
                    MAX_LINE_LENGTH
            );
            if (entry.isBlank()) {
                continue;
            }
            objective.getScore(entry).setScore(line.score());
            newEntries.add(entry);
        }
        previousEntries.put(player.getUniqueId(), newEntries);
    }

    private boolean isPersonalScoreboardEnabled(Player player) {
        SettingsMenuController settingsController =
                plugin.getFeature(SettingsMenuController.class);
        if (settingsController == null) {
            return true;
        }
        try {
            return settingsController.getSettingsService()
                    .isScoreboardEnabled(player.getUniqueId());
        } catch (RuntimeException exception) {
            plugin.getLogger().warning(
                    "Could not read scoreboard preference for "
                            + player.getName() + ": " + exception.getMessage()
            );
            return true;
        }
    }

    private Scoreboard ensurePrivateScoreboard(Player player) {
        Scoreboard current = player.getScoreboard();
        ScoreboardManager manager = Bukkit.getScoreboardManager();
        if (manager == null) {
            return current;
        }
        if (current == null || current == manager.getMainScoreboard()) {
            Scoreboard personal = manager.getNewScoreboard();
            player.setScoreboard(personal);
            return personal;
        }
        return current;
    }

    private List<ScoreboardLine> buildLines(
            Player player,
            boolean personalRowsEnabled
    ) {
        String roleName = roleDisplay.getRole(player)
                .map(RoleDefinition::displayName)
                .orElse("");

        ClusterFeatureModule clusterModule = plugin.getFeature(
                ClusterFeatureModule.class
        );
        ClusterId cluster = clusterModule == null
                ? null
                : clusterModule.getCluster(player).orElse(null);
        String clusterName = cluster == null
                ? "AUTH"
                : cluster.displayName();
        boolean showBalance = cluster != ClusterId.SURVIVAL;

        String balance = "0$";
        long playtimeSeconds = 0L;
        long kills = 0L;
        long deaths = 0L;

        if (showBalance) {
            try {
                balance = MoneyFormatter.format(
                        plugin.getEconomyService().getBalance(player.getUniqueId())
                );
            } catch (RuntimeException ignored) {
                // Keep the sidebar available if balance read fails.
            }
        }

        try {
            PlayerStatistics statistics = plugin.getStatisticsManager()
                    .getStatistics(player.getUniqueId());
            kills = statistics.getKills();
            deaths = statistics.getDeaths();
            playtimeSeconds = statistics.getPlaytimeSeconds()
                    + plugin.getStatisticsManager()
                    .getPlaytimeTracker()
                    .getCurrentSessionSeconds(player.getUniqueId());
        } catch (RuntimeException ignored) {
            // A failed statistics read is displayed as zero until the next refresh.
        }

        return ScoreboardLayout.build(
                personalRowsEnabled,
                player.getName(),
                roleName,
                balance,
                kills,
                deaths,
                playtimeSeconds,
                clusterName,
                showBalance
        );
    }

    public void clear(Player player) {
        if (player != null) {
            previousEntries.remove(player.getUniqueId());
        }
    }

    public void clearAll() {
        previousEntries.clear();
    }
}
