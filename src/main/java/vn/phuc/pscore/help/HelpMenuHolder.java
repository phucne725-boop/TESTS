package vn.phuc.pscore.help;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public final class HelpMenuHolder implements InventoryHolder {

    private final UUID playerId;
    private final HelpTopic selectedTopic;

    private final Map<Integer, HelpMenuAction> actions =
            new HashMap<>();

    private final Map<Integer, HelpTopic> topics =
            new HashMap<>();

    private Inventory inventory;

    public HelpMenuHolder(
            UUID playerId,
            HelpTopic selectedTopic
    ) {
        this.playerId = Objects.requireNonNull(
                playerId,
                "playerId"
        );

        this.selectedTopic = Objects.requireNonNull(
                selectedTopic,
                "selectedTopic"
        );
    }

    public UUID playerId() {
        return playerId;
    }

    public HelpTopic selectedTopic() {
        return selectedTopic;
    }

    public void bind(Inventory inventory) {
        this.inventory = Objects.requireNonNull(inventory);
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    public void setAction(
            int slot,
            HelpMenuAction action
    ) {
        validateSlot(slot);

        actions.put(
                slot,
                Objects.requireNonNull(action)
        );
    }

    public HelpMenuAction getAction(int slot) {
        return actions.get(slot);
    }

    public void setTopic(
            int slot,
            HelpTopic topic
    ) {
        validateSlot(slot);

        topics.put(
                slot,
                Objects.requireNonNull(topic)
        );
    }

    public HelpTopic getTopic(int slot) {
        return topics.get(slot);
    }

    private void validateSlot(int slot) {
        if (slot < 0 || slot >= HelpMenuSettings.INVENTORY_SIZE) {
            throw new IllegalArgumentException(
                    "Invalid help menu slot: " + slot
            );
        }
    }
}
