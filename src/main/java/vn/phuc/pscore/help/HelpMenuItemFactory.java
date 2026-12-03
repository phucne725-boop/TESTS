package vn.phuc.pscore.help;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.List;

public final class HelpMenuItemFactory {

    public ItemStack create(
            Material material,
            String displayName,
            List<String> lore
    ) {
        ItemStack item = new ItemStack(material);

        ItemMeta meta = item.getItemMeta();

        if (meta == null) {
            return item;
        }

        meta.setDisplayName(displayName);

        if (lore != null && !lore.isEmpty()) {
            meta.setLore(List.copyOf(lore));
        }

        item.setItemMeta(meta);
        return item;
    }

    public ItemStack createTopic(
            HelpTopic topic,
            boolean selected
    ) {
        return create(
                topic.icon(),
                HelpMenuText.topicName(topic, selected),
                HelpMenuText.topicButtonLore(topic, selected)
        );
    }

    public ItemStack createContent(HelpTopic topic) {
        return create(
                Material.WRITABLE_BOOK,
                HelpMenuText.contentName(topic),
                HelpMenuText.contentLore(topic)
        );
    }

    public ItemStack createCloseButton() {
        return create(
                Material.BARRIER,
                HelpMenuSettings.CLOSE_NAME,
                List.of("§7Đóng menu hướng dẫn.")
        );
    }

    public ItemStack createBackground() {
        return create(
                Material.BLACK_STAINED_GLASS_PANE,
                " ",
                List.of()
        );
    }
}
