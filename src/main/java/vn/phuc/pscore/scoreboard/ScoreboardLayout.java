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
        return build(
                enabled,
                playerName,
                roleName,
                balance,
                0L,
                0L,
                playtimeMinutes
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
        if (!enabled) {
            return List.of();
        }

        List<ScoreboardLine> lines = new ArrayList<>();

        lines.add(
                new ScoreboardLine(
                        "§b☺ §f" + safe(playerName),
                        6
                )
        );

        if (roleName != null && !roleName.isBlank()) {
            lines.add(
                    new ScoreboardLine(
                            "§d◆ §f" + safe(roleName),
                            5
                    )
            );
        }

        lines.add(
                new ScoreboardLine(
                        "§6$ §f" + safe(balance),
                        4
                )
        );

        lines.add(
                new ScoreboardLine(
                        "§c⚔ §f"
                                + Math.max(0L, kills)
                                + " §7/ §f"
                                + Math.max(0L, deaths),
                        3
                )
        );

        lines.add(
                new ScoreboardLine(
                        "§b◷ §f"
                                + Math.max(0L, playtimeMinutes)
                                + "m",
                        2
                )
        );

        return List.copyOf(lines);
    }

    private static String safe(String value) {
        if (value == null || value.isBlank()) {
            return "-";
        }

        return value
                .replace('\n', ' ')
                .replace('\r', ' ');
    }
}
