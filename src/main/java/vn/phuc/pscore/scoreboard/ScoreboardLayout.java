package vn.phuc.pscore.scoreboard;

import java.util.ArrayList;
import java.util.List;

/** Builds the PS-Smp sidebar in the agreed player/role/economy order. */
public final class ScoreboardLayout {

    private ScoreboardLayout() {
    }

    /** Compatibility overload retained for older integrations. */
    public static List<ScoreboardLine> build(
            boolean enabled,
            boolean showAddressWhenDisabled,
            String playerName,
            String roleName,
            String balance,
            long playtimeMinutes,
            String serverAddress
    ) {
        return build(
                enabled,
                playerName,
                roleName,
                balance,
                0L,
                0L,
                Math.max(0L, playtimeMinutes) * 60L,
                "ECO",
                true
        );
    }

    /** Compatibility overload retained for older integrations. */
    public static List<ScoreboardLine> build(
            boolean enabled,
            String playerName,
            String roleName,
            String balance,
            long kills,
            long deaths,
            long playtimeMinutes
    ) {
        return build(
                enabled,
                playerName,
                roleName,
                balance,
                kills,
                deaths,
                Math.max(0L, playtimeMinutes) * 60L,
                "ECO",
                true
        );
    }

    public static List<ScoreboardLine> build(
            boolean personalRowsEnabled,
            String playerName,
            String roleName,
            String balance,
            long kills,
            long deaths,
            long playtimeSeconds,
            String clusterName,
            boolean showBalance
    ) {
        List<ScoreboardLine> lines = new ArrayList<>();

        if (personalRowsEnabled) {
            lines.add(new ScoreboardLine(
                    "§f" + safe(playerName),
                    6
            ));

            if (roleName != null && !roleName.isBlank()) {
                lines.add(new ScoreboardLine(
                        "§d◆ §f" + safe(roleName),
                        5
                ));
            }

            int score = 4;
            if (showBalance) {
                lines.add(new ScoreboardLine(
                        "§6$ §f" + safe(balance),
                        score--
                ));
            }

            lines.add(new ScoreboardLine(
                    "§c⚔ §f" + Math.max(0L, kills)
                            + "/" + Math.max(0L, deaths),
                    score--
            ));

            lines.add(new ScoreboardLine(
                    "§b◷ §f" + formatPlaytime(playtimeSeconds),
                    score
            ));
        }

        /* The cluster line remains visible when the player hides personal rows. */
        lines.add(new ScoreboardLine(
                "§7Cụm: §f" + safe(clusterName),
                1
        ));

        return List.copyOf(lines);
    }

    public static String formatPlaytime(long seconds) {
        long safeSeconds = Math.max(0L, seconds);
        long days = safeSeconds / 86_400L;
        long hours = (safeSeconds % 86_400L) / 3_600L;
        long minutes = (safeSeconds % 3_600L) / 60L;
        return days + "d " + hours + "h " + minutes + "m";
    }

    private static String safe(String value) {
        if (value == null || value.isBlank()) {
            return "-";
        }
        return value.replace('\n', ' ').replace('\r', ' ');
    }
}
