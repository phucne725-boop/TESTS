package vn.phuc.pscore.help;

import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import vn.phuc.pscore.PSCore;

import java.util.Objects;

public final class HelpMenuController
        implements PSCore.FeatureModule, Listener {

    private PSCore plugin;
    private HelpMenuRenderer renderer;

    public HelpMenuController() {
    }

    @Override
    public void enable(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin);
        this.renderer = new HelpMenuRenderer();

        PluginCommand command = plugin.getCommand("huongdan");

        if (command == null) {
            throw new IllegalStateException(
                    "Command 'huongdan' is missing from plugin.yml."
            );
        }

        command.setExecutor(new HelpCommand(this));

        Bukkit.getPluginManager().registerEvents(
                this,
                plugin
        );
    }

    public void open(Player player) {
        open(player, HelpTopic.GENERAL);
    }

    public void open(
            Player player,
            HelpTopic topic
    ) {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(topic, "topic");

        if (!player.isOnline()) {
            return;
        }

        if (renderer == null) {
            throw new IllegalStateException(
                    "HelpMenuController has not been enabled."
            );
        }

        player.openInventory(
                renderer.render(player, topic)
        );
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        Inventory topInventory =
                event.getView().getTopInventory();

        if (!(topInventory.getHolder()
                instanceof HelpMenuHolder holder)) {
            return;
        }

        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }

        if (!holder.playerId().equals(player.getUniqueId())) {
            return;
        }

        if (event.getClickedInventory() != topInventory) {
            return;
        }

        int slot = event.getRawSlot();

        if (slot < 0 || slot >= topInventory.getSize()) {
            return;
        }

        HelpMenuAction action = holder.getAction(slot);

        if (action == null) {
            return;
        }

        switch (action) {
            case CLOSE -> player.closeInventory();

            case OPEN_TOPIC -> {
                HelpTopic topic = holder.getTopic(slot);

                if (topic != null) {
                    open(player, topic);
                }
            }
        }
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder()
                instanceof HelpMenuHolder) {
            event.setCancelled(true);
        }
    }

    @Override
    public void disable() {
        renderer = null;
        plugin = null;
    }
            }
