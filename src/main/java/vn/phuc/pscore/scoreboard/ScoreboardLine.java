package vn.phuc.pscore.scoreboard;

import java.util.Objects;

/** One rendered sidebar row and its scoreboard position. */
public record ScoreboardLine(String text, int score) {

    public ScoreboardLine {
        Objects.requireNonNull(text, "text");

        if (text.isBlank()) {
            throw new IllegalArgumentException(
                    "Scoreboard line cannot be blank."
            );
        }
    }
}
