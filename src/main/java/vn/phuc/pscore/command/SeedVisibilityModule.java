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
import java.util.Set;

/**
 * Hides and blocks the Seed and plugin-information commands for every player.
 * This module applies in every world, so it covers both PS-Eco and PS-Chill.
 */
public final class SeedVisibilityModule
        implements PSCore.FeatureModule, Listener {

    private static final Set<String> BLOCKED_ROOTS = Set.of(
            "seed",
            "plugin",
            "plugins",
            "pl"
    );

    @Override
    public void enable(PSCore plugin) {
        Objects.requireNonNull(plugin, "plugin");

        Bukkit.getPluginManager().registerEvents(this, plugin);

        plugin.getLogger().info(
                "Seed and plugin-information commands are hidden and blocked for players."
        );
    }

    @Override
    public void disable() {
        // Bukkit automatically unregisters this listener when the plugin disables.
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerCommand(PlayerCommandPreprocessEvent event) {
        if (!isBlockedInvocation(event.getMessage())) {
            return;
        }

        event.setCancelled(true);
        event.getPlayer().sendMessage("§cLệnh này không khả dụng.");
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerCommandSend(PlayerCommandSendEvent event) {
        event.getCommands().removeIf(
                SeedVisibilityModule::isBlockedLabel
        );
    }

    private static boolean isBlockedInvocation(String rawCommand) {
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

        if (isBlockedLabel(tokens[0])) {
            return true;
        }

        // Also reject indirect execution such as /execute ... run seed.
        if (isCommandLabel(tokens[0], "execute")) {
            for (int index = 1; index + 1 < tokens.length; index++) {
                if (isCommandLabel(tokens[index], "run")
                        && isBlockedLabel(tokens[index + 1])) {
                    return true;
                }
            }
        }

        return false;
    }

    private static boolean isBlockedLabel(String value) {
        if (value == null || value.isBlank()) {
            return false;
        }

        String label = value.toLowerCase(Locale.ROOT);
        int namespaceSeparator = label.lastIndexOf(':');

        if (namespaceSeparator >= 0) {
            label = label.substring(namespaceSeparator + 1);
        }

        return BLOCKED_ROOTS.contains(label);
    }

    private static boolean isCommandLabel(
            String value,
            String expected
    ) {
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
