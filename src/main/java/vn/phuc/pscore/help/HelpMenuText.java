package vn.phuc.pscore.help;

import java.util.ArrayList;
import java.util.List;

public final class HelpMenuText {

    private HelpMenuText() {
    }

    public static String topicName(
            HelpTopic topic,
            boolean selected
    ) {
        return (selected ? "§a▶ " : "§e")
                + topic.displayName();
    }

    public static List<String> topicButtonLore(
            HelpTopic topic,
            boolean selected
    ) {
        List<String> lore = new ArrayList<>();

        lore.add("§7" + topic.description());
        lore.add(" ");

        if (selected) {
            lore.add("§aĐang xem chủ đề này");
        } else {
            lore.add("§eNhấn để xem hướng dẫn");
        }

        return lore;
    }

    public static String contentName(HelpTopic topic) {
        return "§eHướng dẫn: " + topic.displayName();
    }

    public static List<String> contentLore(HelpTopic topic) {
        List<String> lore = new ArrayList<>();

        lore.add("§8PS-Smp");
        lore.add(" ");

        lore.addAll(topic.lines());

        lore.add(" ");
        lore.add("§8Chọn chủ đề khác ở phía trên");
        lore.add("§8để xem hướng dẫn tương ứng.");

        return lore;
    }
}
