package vn.phuc.pscore.discord;

import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.server.ServerCommandEvent;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.cluster.ClusterFeatureModule;
import vn.phuc.pscore.cluster.ClusterId;
import vn.phuc.pscore.role.RoleCombinationPolicy;
import vn.phuc.pscore.role.RoleDisplayService;
import vn.phuc.pscore.role.RoleService;

import java.util.Objects;

/** Relays Minecraft chat to the matching Discord cluster channel. */
public final class DiscordChatRelayListener implements Listener {

    private static final PlainTextComponentSerializer PLAIN =
            PlainTextComponentSerializer.plainText();

    private final PSCore plugin;
    private final DiscordBridgeFeatureModule bridge;
    private final ClusterFeatureModule clusters;
    private final RoleDisplayService roleDisplay;
    private final RoleService roleService;

    public DiscordChatRelayListener(
            PSCore plugin,
            DiscordBridgeFeatureModule bridge,
            ClusterFeatureModule clusters,
            RoleDisplayService roleDisplay,
            RoleService roleService
    ) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.bridge = Objects.requireNonNull(bridge, "bridge");
        this.clusters = Objects.requireNonNull(clusters, "clusters");
        this.roleDisplay = Objects.requireNonNull(roleDisplay, "roleDisplay");
        this.roleService = Objects.requireNonNull(roleService, "roleService");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        Player source = event.getPlayer();
        Component sourceDisplayName = source.displayName();
        Component message = event.message();
        ChatRenderer renderer = event.renderer();

        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!source.isOnline()) {
                return;
            }

            ClusterId cluster = clusters.getCluster(source).orElse(null);
            if (cluster == null) {
                return;
            }

            Component rendered;
            try {
                rendered = renderer.render(source, sourceDisplayName, message, source);
            } catch (RuntimeException exception) {
                rendered = sourceDisplayName
                        .append(Component.text(" : "))
                        .append(message);
            }

            String formattedLine = PLAIN.serialize(rendered).strip();
            String displayName = PLAIN.serialize(source.displayName()).strip();
            String plainMessage = PLAIN.serialize(message).strip();

            if (!formattedLine.isBlank()
                    && !plainMessage.isBlank()
                    && plainMessage.length() <= 1_000
                    && displayName.length() <= 180) {

                String role = roleDisplay.getRole(source)
                        .map(roleDisplay::formatRole)
                        .orElse("");

                var assignments = roleService.findAll(source.getUniqueId());

                boolean donaterCombined = assignments.stream()
                        .anyMatch(assignment ->
                                RoleCombinationPolicy.isDonater(assignment.roleId()))
                        && assignments.stream()
                        .anyMatch(assignment ->
                                !RoleCombinationPolicy.isDonater(assignment.roleId()));

                bridge.enqueueMinecraftChat(
                        cluster.key(),
                        source.getUniqueId().toString(),
                        source.getName(),
                        role,
                        displayName,
                        donaterCombined,
                        plainMessage
                );
            }
        });
    }

    /** Captures console/host say messages without relaying unrelated commands. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onServerSay(ServerCommandEvent event) {
        String raw = event.getCommand();

        if (raw == null || raw.isBlank()) {
            return;
        }

        String command = raw.trim();

        if (command.startsWith("/")) {
            command = command.substring(1).trim();
        }

        int separator = command.indexOf(' ');
        String label = separator < 0
                ? command
                : command.substring(0, separator);

        int namespace = label.lastIndexOf(':');

        if (namespace >= 0) {
            label = label.substring(namespace + 1);
        }

        if (!label.equalsIgnoreCase("say") || separator < 0) {
            return;
        }

        String content = command.substring(separator + 1).trim();

        if (!content.isBlank() && content.length() <= 500) {
            bridge.enqueueBroadcastChat(content);
        }
    }
}
