package vn.phuc.pscore.help;

import java.util.List;

public final class HelpMenuLayout {

    public static final List<Integer> TOPIC_SLOTS = List.of(
            10, 11, 12, 13, 14, 15, 16, 19, 20
    );

    public static final int CONTENT_SLOT = 31;

    public static final int CLOSE_SLOT = 49;

    private HelpMenuLayout() {
    }

    public static int topicSlot(int index) {
        if (index < 0 || index >= TOPIC_SLOTS.size()) {
            throw new IllegalArgumentException(
                    "Invalid help topic index."
            );
        }

        return TOPIC_SLOTS.get(index);
    }
}
