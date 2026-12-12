package vn.phuc.pscore.command;

import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerCommandSendEvent;
import vn.phuc.pscore.PSCore;

import java.util.Locale;
import java.util.Objects;

/** Hides the seed command from player suggestions and blocks player use. */
public final class SeedVisibilityModule
        implements PSCore.FeatureModule, Listener {

    @Override
    public void enable(PSCore plugin) {
        Objects.requireNonNull(plugin, "plugin");
        Bukkit.getPluginManager().registerEvents(this, plugin);
        plugin.getLogger().info(
                "Seed command is hidden from player suggestions and blocked for players."
        );
    }

    @Override
    public void disable() {
        // Bukkit automatically unregisters this listener when the plugin disables.
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerCommand(PlayerCommandPreprocessEvent event) {
        if (isSeedInvocation(event.getMessage())) {
            event.setCancelled(true);
            event.getPlayer().sendMessage("§cLệnh này không khả dụng.");
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerCommandSend(PlayerCommandSendEvent event) {
        event.getCommands().removeIf(SeedVisibilityModule::isSeedLabel);
    }

    private static boolean isSeedInvocation(String rawCommand) {
        if (rawCommand == null || rawCommand.isBlank()) {
            return false;
        }

        String command = rawCommand.trim();
        if (command.startsWith("/")) {
            command = command.substring(1).trim();
        }
        if (command.isEmpty()) {
            return false;
        }

        String[] tokens = command.split("\\s+");
        if (isSeedLabel(tokens[0])) {
            return true;
        }

        // Block /execute ... run seed as an indirect invocation as well.
        if (isCommandLabel(tokens[0], "execute")) {
            for (int index = 1; index + 1 < tokens.length; index++) {
                if (isCommandLabel(tokens[index], "run")
                        && isSeedLabel(tokens[index + 1])) {
                    return true;
                }
            }
        }

        return false;
    }

    private static boolean isSeedLabel(String value) {
        return isCommandLabel(value, "seed");
    }

    private static boolean isCommandLabel(String value, String expected) {
        if (value == null || value.isBlank()) {
            return false;
        }

        String label = value.toLowerCase(Locale.ROOT);
        int namespaceSeparator = label.lastIndexOf(':');
        if (namespaceSeparator >= 0) {
            label = label.substring(namespaceSeparator + 1);
        }
        return label.equals(expected);
    }
        }
