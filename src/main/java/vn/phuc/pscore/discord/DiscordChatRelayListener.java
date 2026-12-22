package vn.phuc.pscore.discord;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.cluster.ClusterFeatureModule;
import vn.phuc.pscore.cluster.ClusterId;
import vn.phuc.pscore.role.RoleDefinition;
import vn.phuc.pscore.role.RoleDisplayService;

import java.util.Objects;

/** Relays public Minecraft chat to the correct cluster-specific Discord channel. */
public final class DiscordChatRelayListener implements Listener {

    private static final PlainTextComponentSerializer PLAIN =
            PlainTextComponentSerializer.plainText();

    private final PSCore plugin;
    private final DiscordBridgeFeatureModule bridge;
    private final ClusterFeatureModule clusters;
    private final RoleDisplayService roles;

    public DiscordChatRelayListener(
            PSCore plugin,
            DiscordBridgeFeatureModule bridge,
            ClusterFeatureModule clusters,
            RoleDisplayService roles
    ) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.bridge = Objects.requireNonNull(bridge, "bridge");
        this.clusters = Objects.requireNonNull(clusters, "clusters");
        this.roles = Objects.requireNonNull(roles, "roles");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        String message = PLAIN.serialize(event.message()).trim();
        if (message.isBlank() || message.length() > 500) {
            return;
        }

        Player player = event.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            ClusterId cluster = clusters.getCluster(player).orElse(null);
            if (cluster == null) {
                return;
            }
            String role = roles.getRole(player)
                    .map(RoleDefinition::displayName)
                    .orElse("");
            bridge.enqueueMinecraftChat(
                    cluster.key(),
                    player.getUniqueId().toString(),
                    player.getName(),
                    role,
                    message
            );
        });
    }
}
