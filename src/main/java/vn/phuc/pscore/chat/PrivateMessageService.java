package vn.phuc.pscore.chat;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.settings.CommunicationSettingsAccess;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Keeps native Paper /msg and /r commands intact while applying PSCore's
 * block and private-message preferences before those commands are dispatched.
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
    private PSCore plugin;

    @Override
    public void enable(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        Bukkit.getPluginManager().registerEvents(this, plugin);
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
                return; // Let the native command return its normal target error.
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
                return; // Preserve native /r behavior when PSCore has no known pair.
            }
            Player target = Bukkit.getPlayer(partnerId);
            if (target != null && target.isOnline() && !mayMessage(sender, target)) {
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

    @EventHandler(priority = EventPriority.HIGH)
    public void onAsyncChat(AsyncChatEvent event) {
        UUID senderId = event.getPlayer().getUniqueId();
        event.viewers().removeIf(viewer ->
                viewer instanceof Player recipient
                        && !recipient.getUniqueId().equals(senderId)
                        && !CommunicationSettingsAccess.isPublicChatEnabledCached(
                                recipient.getUniqueId()
                        )
        );
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerDeath(PlayerDeathEvent event) {
        if (!event.getShowDeathMessages()) {
            event.deathMessage(null);
            return;
        }

        Component message = event.deathMessage();
        event.deathMessage(null);
        if (message == null) {
            return;
        }

        for (Player recipient : Bukkit.getOnlinePlayers()) {
            if (CommunicationSettingsAccess.isDeathAnnouncementsEnabled(
                    recipient.getUniqueId()
            )) {
                recipient.sendMessage(message);
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID quitterId = event.getPlayer().getUniqueId();
        lastPartner.remove(quitterId);
        lastPartner.entrySet().removeIf(
                entry -> entry.getValue().equals(quitterId)
        );
    }

    @Override
    public void disable() {
        lastPartner.clear();
        plugin = null;
    }
}
