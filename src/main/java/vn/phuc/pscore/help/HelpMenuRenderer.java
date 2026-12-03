package vn.phuc.pscore.help;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

import java.util.Objects;

public final class HelpMenuRenderer {

    private final HelpMenuItemFactory itemFactory;

    public HelpMenuRenderer() {
        this.itemFactory = new HelpMenuItemFactory();
    }

    public Inventory render(
            Player player,
            HelpTopic selectedTopic
    ) {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(selectedTopic, "selectedTopic");

        HelpMenuHolder holder = new HelpMenuHolder(
                player.getUniqueId(),
                selectedTopic
        );

        Inventory inventory = Bukkit.createInventory(
                holder,
                HelpMenuSettings.INVENTORY_SIZE,
                HelpMenuSettings.INVENTORY_TITLE
        );

        holder.bind(inventory);

        renderBackground(inventory);
        renderTopics(inventory, holder);
        renderContent(inventory, selectedTopic);
        renderCloseButton(inventory, holder);

        return inventory;
    }

    private void renderBackground(Inventory inventory) {
        for (int slot = 0; slot < 9; slot++) {
            inventory.setItem(
                    slot,
                    itemFactory.createBackground()
            );
        }

        for (int slot = 45; slot < 54; slot++) {
            inventory.setItem(
                    slot,
                    itemFactory.createBackground()
            );
        }
    }

    private void renderTopics(
            Inventory inventory,
            HelpMenuHolder holder
    ) {
        HelpTopic[] topics = HelpTopic.values();

        if (topics.length > HelpMenuLayout.TOPIC_SLOTS.size()) {
            throw new IllegalStateException(
                    "Help menu has more topics than available slots."
            );
        }

        for (int index = 0; index < topics.length; index++) {
            HelpTopic topic = topics[index];
            int slot = HelpMenuLayout.topicSlot(index);

            holder.setAction(
                    slot,
                    HelpMenuAction.OPEN_TOPIC
            );

            holder.setTopic(slot, topic);

            inventory.setItem(
                    slot,
                    itemFactory.createTopic(
                            topic,
                            topic == holder.selectedTopic()
                    )
            );
        }
    }

    private void renderContent(
            Inventory inventory,
            HelpTopic selectedTopic
    ) {
        inventory.setItem(
                HelpMenuLayout.CONTENT_SLOT,
                itemFactory.createContent(selectedTopic)
        );
    }

    private void renderCloseButton(
            Inventory inventory,
            HelpMenuHolder holder
    ) {
        int slot = HelpMenuLayout.CLOSE_SLOT;

        holder.setAction(
                slot,
                HelpMenuAction.CLOSE
        );

        inventory.setItem(
                slot,
                itemFactory.createCloseButton()
        );
    }
}
