
package vn.phuc.pscore.chat;

import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.cluster.ClusterFeatureModule;
import vn.phuc.pscore.cluster.ClusterId;
import vn.phuc.pscore.settings.CommunicationSettingsAccess;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Applies private-message preferences, isolates public chat and death
 * announcements by cluster, and hides server join/quit broadcasts.
 */
public final class PrivateMessageService implements PSCore.FeatureModule, Listener {

    private static final Map<String, Boolean> DIRECT_MESSAGE_COMMANDS = Map.of(
            "msg", true,
            "tell", true,
            "w", true,
            "whisper", true
    );
    private static final Map<String, Boolean> REPLY_COMMANDS = Map.of(
            "r", true,
            "reply", true
    );

    private final Map<UUID, UUID> lastPartner = new HashMap<>();

    /** Read on Paper's async chat thread; written only on the server thread. */
    private final Map<UUID, ClusterId> clusterSnapshot =
            new ConcurrentHashMap<>();

    private PSCore plugin;
    private BukkitTask clusterSnapshotTask;

    @Override
    public void enable(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        Bukkit.getPluginManager().registerEvents(this, plugin);

        // ClusterFeatureModule is enabled later in the packaged feature order.
        // Refreshing on the main thread avoids touching its HashMap from AsyncChatEvent.
        clusterSnapshotTask = Bukkit.getScheduler().runTaskTimer(
                plugin,
                this::refreshClusterSnapshot,
                1L,
                1L
        );
    }

    private void refreshClusterSnapshot() {
        if (plugin == null) {
            return;
        }

        ClusterFeatureModule clusters = plugin.getFeature(
                ClusterFeatureModule.class
        );
        if (clusters == null) {
            clusterSnapshot.clear();
            return;
        }

        for (Player player : Bukkit.getOnlinePlayers()) {
            ClusterId cluster = clusters.getCluster(player).orElse(null);
            if (cluster == null) {
                clusterSnapshot.remove(player.getUniqueId());
            } else {
                clusterSnapshot.put(player.getUniqueId(), cluster);
            }
        }

        clusterSnapshot.keySet().removeIf(
                playerId -> Bukkit.getPlayer(playerId) == null
        );
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPrivateMessageCommand(PlayerCommandPreprocessEvent event) {
        Player sender = event.getPlayer();
        String message = event.getMessage();
        if (message == null || !message.startsWith("/")) {
            return;
        }

        String body = message.substring(1).trim();
        if (body.isEmpty()) {
            return;
        }

        String[] parts = body.split("\\s+", 3);
        String label = normalizeLabel(parts[0]);

        if (DIRECT_MESSAGE_COMMANDS.containsKey(label)) {
            if (parts.length < 2) {
                return;
            }
            Player target = findOnlinePlayer(parts[1]);
            if (target == null) {
                return;
            }
            if (!mayMessage(sender, target)) {
                event.setCancelled(true);
                return;
            }
            rememberPair(sender.getUniqueId(), target.getUniqueId());
            return;
        }

        if (REPLY_COMMANDS.containsKey(label)) {
            UUID partnerId = lastPartner.get(sender.getUniqueId());
            if (partnerId == null) {
                return;
            }

            Player target = Bukkit.getPlayer(partnerId);
            if (target != null
                    && target.isOnline()
                    && !mayMessage(sender, target)) {
                event.setCancelled(true);
            }
        }
    }

    private boolean mayMessage(Player sender, Player target) {
        if (ChatBlockAccess.isBlockedEitherWay(
                sender.getUniqueId(),
                target.getUniqueId()
        )) {
            sender.sendMessage(
                    "§cBạn không thể nhắn tin riêng cho người chơi đã chặn hoặc bị bạn chặn."
            );
            return false;
        }

        if (!CommunicationSettingsAccess.isPrivateMessagesEnabled(
                target.getUniqueId()
        )) {
            sender.sendMessage(
                    "§cNgười chơi này đã tắt nhận tin nhắn riêng trong /setting."
            );
            return false;
        }
        return true;
    }

    private void rememberPair(UUID first, UUID second) {
        lastPartner.put(first, second);
        lastPartner.put(second, first);
    }

    private String normalizeLabel(String label) {
        String normalized = label.toLowerCase(Locale.ROOT);
        int colon = normalized.lastIndexOf(':');
        return colon >= 0 ? normalized.substring(colon + 1) : normalized;
    }

    private Player findOnlinePlayer(String name) {
        Player exact = Bukkit.getPlayerExact(name);
        if (exact != null) {
            return exact;
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getName().equalsIgnoreCase(name)) {
                return player;
            }
        }
        return null;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onAsyncChat(AsyncChatEvent event) {
        UUID senderId = event.getPlayer().getUniqueId();
        ClusterId senderCluster = clusterSnapshot.get(senderId);

        // Auth Lobby and players who have not selected a cluster cannot speak
        // in public chat. A recipient must be in the same cluster as the sender.
        if (senderCluster == null) {
            event.setCancelled(true);
            return;
        }

        event.viewers().removeIf(viewer -> {
            if (!(viewer instanceof Player recipient)) {
                return false;
            }
            UUID recipientId = recipient.getUniqueId();
            if (recipientId.equals(senderId)) {
                return false;
            }
            return clusterSnapshot.get(recipientId) != senderCluster
                    || !CommunicationSettingsAccess.isPublicChatEnabledCached(
                            recipientId
                    );
        });

        // Preserve the player's formatted display name, but remove the default
        // angle-bracket style from public chat.
        event.renderer(ChatRenderer.viewerUnaware(
                (source, displayName, message) -> displayName
                        .append(Component.text(" » ", NamedTextColor.DARK_GRAY))
                        .append(message)
        ));
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerDeath(PlayerDeathEvent event) {
        Component message = event.deathMessage();
        event.deathMessage(null);

        if (!event.getShowDeathMessages() || message == null || plugin == null) {
            return;
        }

        ClusterFeatureModule clusters = plugin.getFeature(
                ClusterFeatureModule.class
        );
        if (clusters == null) {
            return;
        }

        ClusterId deathCluster = clusters.getCluster(event.getEntity()).orElse(null);
        if (deathCluster == null) {
            return;
        }

        for (Player recipient : Bukkit.getOnlinePlayers()) {
            if (clusters.getCluster(recipient).orElse(null) == deathCluster
                    && CommunicationSettingsAccess.isDeathAnnouncementsEnabled(
                            recipient.getUniqueId()
                    )) {
                recipient.sendMessage(message);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onJoin(PlayerJoinEvent event) {
        event.joinMessage(null);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onQuit(PlayerQuitEvent event) {
        event.quitMessage(null);

        UUID quitterId = event.getPlayer().getUniqueId();
        clusterSnapshot.remove(quitterId);
        lastPartner.remove(quitterId);
        lastPartner.entrySet().removeIf(
                entry -> entry.getValue().equals(quitterId)
        );
    }

    @Override
    public void disable() {
        if (clusterSnapshotTask != null) {
            clusterSnapshotTask.cancel();
            clusterSnapshotTask = null;
        }
        lastPartner.clear();
        clusterSnapshot.clear();
        plugin = null;
    }
}
