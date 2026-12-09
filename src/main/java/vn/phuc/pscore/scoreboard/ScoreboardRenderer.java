
package vn.phuc.pscore.scoreboard;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.ScoreboardManager;
import vn.phuc.pscore.PSCore;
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
            ChatColor.GOLD + "ツ PS-Smp";

    private final PSCore plugin;
    private final RoleDisplayService roleDisplay;

    private final Map<UUID, Set<String>> previousEntries =
            new HashMap<>();

    public ScoreboardRenderer(
            PSCore plugin,
            RoleDisplayService roleDisplay
    ) {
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

        boolean personallyEnabled =
                isPersonalScoreboardEnabled(player);

        boolean enabled = globallyEnabled && personallyEnabled;

        boolean showAddressWhenDisabled =
                plugin.getConfig().getBoolean(
                        "scoreboard.show-server-address-when-disabled",
                        true
                );

        if (!enabled && !showAddressWhenDisabled) {
            ScoreboardManager manager =
                    Bukkit.getScoreboardManager();

            if (manager != null) {
                player.setScoreboard(
                        manager.getMainScoreboard()
                );

                roleDisplay.refreshBoard(player);
            }

            previousEntries.remove(player.getUniqueId());
            return;
        }

        Scoreboard currentScoreboard = player.getScoreboard();
        Scoreboard board = ensurePrivateScoreboard(player);

        if (board != currentScoreboard) {
            roleDisplay.refreshBoard(player);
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

        List<ScoreboardLine> lines = buildLines(
                player,
                enabled,
                showAddressWhenDisabled
        );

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

        previousEntries.put(
                player.getUniqueId(),
                newEntries
        );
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
                            + player.getName()
                            + ": "
                            + exception.getMessage()
            );

            return true;
        }
    }

    private Scoreboard ensurePrivateScoreboard(Player player) {
        Scoreboard current = player.getScoreboard();
        ScoreboardManager manager =
                Bukkit.getScoreboardManager();

        if (manager == null) {
            return current;
        }

        if (current == null
                || current == manager.getMainScoreboard()) {
            Scoreboard personal = manager.getNewScoreboard();
            player.setScoreboard(personal);
            return personal;
        }

        return current;
    }

    private List<ScoreboardLine> buildLines(
            Player player,
            boolean enabled,
            boolean showAddressWhenDisabled
    ) {
        String roleName = roleDisplay.getRole(player)
                .map(RoleDefinition::displayName)
                .orElse("");

        String balance = "0$";
        long playtimeSeconds = 0L;

        try {
            balance = MoneyFormatter.format(
                    plugin.getEconomyService().getBalance(
                            player.getUniqueId()
                    )
            );
        } catch (RuntimeException ignored) {
            // Keep the sidebar available if a balance read temporarily fails.
        }

        try {
            PlayerStatistics statistics =
                    plugin.getStatisticsManager().getStatistics(
                            player.getUniqueId()
                    );

            playtimeSeconds = statistics.getPlaytimeSeconds()
                    + plugin.getStatisticsManager()
                    .getPlaytimeTracker()
                    .getCurrentSessionSeconds(
                            player.getUniqueId()
                    );

        } catch (RuntimeException ignored) {
            // A failed statistics read is displayed as 0m until the next refresh.
        }

        String address =
                plugin.getConfigManager().getServerAddress();

        return ScoreboardLayout.build(
                enabled,
                showAddressWhenDisabled,
                player.getName(),
                roleName,
                balance,
                playtimeSeconds / 60L,
                address
        );
    }

    public void clear(Player player) {
        if (player == null) {
            return;
        }

        previousEntries.remove(player.getUniqueId());
    }

    public void clearAll() {
        previousEntries.clear();
    }
}
