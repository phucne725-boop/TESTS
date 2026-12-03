package vn.phuc.pscore.scoreboard;

import java.util.ArrayList;
import java.util.List;

/** Builds the compact PS-Smp sidebar layout. */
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
        List<ScoreboardLine> lines = new ArrayList<>();

        if (!enabled) {
            if (showAddressWhenDisabled) {
                lines.add(new ScoreboardLine(
                        "§8IP: §7" + safe(serverAddress),
                        1
                ));
            }
            return List.copyOf(lines);
        }

        lines.add(new ScoreboardLine(
                "§e✦ §f" + safe(playerName),
                5
        ));

        if (roleName != null && !roleName.isBlank()) {
            lines.add(new ScoreboardLine(
                    "§d◆ §f" + safe(roleName),
                    4
            ));
        }

        lines.add(new ScoreboardLine(
                "§6$ §f" + safe(balance),
                3
        ));

        lines.add(new ScoreboardLine(
                "§b◷ §f" + Math.max(0L, playtimeMinutes) + "m",
                2
        ));

        lines.add(new ScoreboardLine(
                "§8IP: §7" + safe(serverAddress),
                1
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
