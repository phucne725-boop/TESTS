package vn.phuc.pscore.chat;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.settings.CommunicationSettingsAccess;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public final class PrivateMessageService
        implements PSCore.FeatureModule, CommandExecutor, Listener {

    private final Map<UUID, UUID> lastPartner = new HashMap<>();

    private PSCore plugin;

    public PrivateMessageService() {
    }

    @Override
    public void enable(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin);

        registerCommand("nr");
        registerCommand("r");

        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    private void registerCommand(String name) {
        PluginCommand command = plugin.getCommand(name);

        if (command == null) {
            throw new IllegalStateException(
                    "Command '" + name + "' is missing from plugin.yml."
            );
        }

        command.setExecutor(this);
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(
                    "§cLệnh này chỉ dành cho người chơi."
            );
            return true;
        }

        String commandName = command.getName()
                .toLowerCase(Locale.ROOT);

        if (commandName.equals("nr")) {
            sendNewMessage(player, args);
            return true;
        }

        if (commandName.equals("r")) {
            reply(player, args);
            return true;
        }

        return true;
    }

    private void sendNewMessage(Player sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(
                    "§eSử dụng: /nr <người chơi> <nội dung>"
            );
            return;
        }

        Player target = findOnlinePlayer(args[0]);

        if (target == null) {
            sender.sendMessage(
                    "§cKhông tìm thấy người chơi đang trực tuyến."
            );
            return;
        }

        if (target.getUniqueId().equals(sender.getUniqueId())) {
            sender.sendMessage(
                    "§cBạn không thể nhắn tin riêng cho chính mình."
            );
            return;
        }

        String content = joinArguments(args, 1);

        if (content.isBlank()) {
            sender.sendMessage(
                    "§cNội dung tin nhắn không được để trống."
            );
            return;
        }

        deliver(sender, target, content);
    }

    private void reply(Player sender, String[] args) {
        if (args.length < 1) {
            sender.sendMessage(
                    "§eSử dụng: /r <nội dung>"
            );
            return;
        }

        String content = joinArguments(args, 0);

        if (content.isBlank()) {
            sender.sendMessage(
                    "§cNội dung tin nhắn không được để trống."
            );
            return;
        }

        UUID partnerId = lastPartner.get(sender.getUniqueId());

        if (partnerId == null) {
            sender.sendMessage(
                    "§cBạn chưa có cuộc trò chuyện riêng nào để trả lời."
            );
            return;
        }

        Player target = Bukkit.getPlayer(partnerId);

        if (target == null || !target.isOnline()) {
            sender.sendMessage(
                    "§cNgười chơi trong cuộc trò chuyện hiện không trực tuyến."
            );
            return;
        }

        deliver(sender, target, content);
    }

    private void deliver(
            Player sender,
            Player target,
            String content
    ) {
        if (ChatBlockAccess.isBlockedEitherWay(
                sender.getUniqueId(),
                target.getUniqueId()
        )) {
            sender.sendMessage(
                    "§cBạn không thể nhắn tin riêng cho người chơi đã chặn hoặc bị bạn chặn."
            );
            return;
        }

        if (!CommunicationSettingsAccess.isPrivateMessagesEnabled(
                target.getUniqueId()
        )) {
            sender.sendMessage(
                    "§cNgười chơi này đã tắt nhận tin nhắn riêng trong /setting."
            );
            return;
        }

        lastPartner.put(
                sender.getUniqueId(),
                target.getUniqueId()
        );

        lastPartner.put(
                target.getUniqueId(),
                sender.getUniqueId()
        );

        sender.sendMessage(
                "§8[§aBạn §7→ §f" + target.getName() + "§8] §f" + content
        );

        target.sendMessage(
                "§8[§f" + sender.getName() + " §7→ §aBạn§8] §f" + content
        );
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

    private String joinArguments(String[] args, int start) {
        StringBuilder builder = new StringBuilder();

        for (int i = start; i < args.length; i++) {
            if (i > start) {
                builder.append(' ');
            }

            builder.append(args[i]);
        }

        return builder.toString().trim();
    }

    /** Removes recipients who disabled public chat without querying SQLite asynchronously. */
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

    /** Re-broadcasts death messages only to players who enabled the preference. */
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
