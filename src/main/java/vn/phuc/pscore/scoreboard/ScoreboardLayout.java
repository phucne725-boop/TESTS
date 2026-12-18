package vn.phuc.pscore.scoreboard;

import java.util.ArrayList;
import java.util.List;

/** Builds the compact PS-Smp sidebar layout for either cluster. */
public final class ScoreboardLayout {

    private ScoreboardLayout() {
    }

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
                playtimeMinutes,
                "ECO",
                true
        );
    }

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
                playtimeMinutes,
                "ECO",
                true
        );
    }

    public static List<ScoreboardLine> build(
            boolean enabled,
            String playerName,
            String roleName,
            String balance,
            long kills,
            long deaths,
            long playtimeMinutes,
            String clusterName,
            boolean showBalance
    ) {
        if (!enabled) {
            return List.of();
        }

        List<ScoreboardLine> lines = new ArrayList<>();
        lines.add(new ScoreboardLine("§b☺ §f" + safe(playerName), 7));
        lines.add(new ScoreboardLine(
                "§7Cụm: §f" + safe(clusterName),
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
                    score
            ));
            score--;
        }

        lines.add(new ScoreboardLine(
                "§c⚔ §f" + Math.max(0L, kills)
                        + " §7/ §f" + Math.max(0L, deaths),
                score--
        ));
        lines.add(new ScoreboardLine(
                "§b◷ §f" + Math.max(0L, playtimeMinutes) + "m",
                score
        ));
        return List.copyOf(lines);
    }

    private static String safe(String value) {
        if (value == null || value.isBlank()) {
            return "-";
        }
        return value.replace('\n', ' ').replace('\r', ' ');
    }
}
