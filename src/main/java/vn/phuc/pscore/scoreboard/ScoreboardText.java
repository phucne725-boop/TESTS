package vn.phuc.pscore.scoreboard;

import org.bukkit.ChatColor;

/** Legacy color and line-length helpers used by the Bukkit sidebar API. */
public final class ScoreboardText {

    private ScoreboardText() {
    }

    public static String color(String text) {
        if (text == null) {
            return "";
        }
        return ChatColor.translateAlternateColorCodes('&', text);
    }

    public static String fitLine(String text, int maximumLength) {
        if (text == null || maximumLength < 1) {
            return "";
        }

        if (text.length() <= maximumLength) {
            return text;
        }

        int end = maximumLength;
        if (text.charAt(end - 1) == ChatColor.COLOR_CHAR) {
            end--;
        }

        return text.substring(0, end);
    }
}
