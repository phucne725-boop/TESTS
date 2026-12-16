package vn.phuc.pscore.auth;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Handles private authentication input from chat. Password messages are cancelled before broadcast. */
public final class AuthChatInputListener implements Listener {

    private static final int MAX_PASSWORD_LENGTH = 64;

    private final Plugin plugin;
    private final AuthFormCoordinator coordinator;
    private final Map<UUID, InputSession> sessions = new ConcurrentHashMap<>();

    public AuthChatInputListener(Plugin plugin, AuthFormCoordinator coordinator) {
        this.plugin = plugin;
        this.coordinator = coordinator;
    }

    public boolean begin(Player player, AuthFormType type) {
        if (player == null || !player.isOnline()
                || (type != AuthFormType.LOGIN && type != AuthFormType.REGISTER)) {
            return false;
        }

        UUID playerId = player.getUniqueId();
        InputSession session = new InputSession(type);
        if (sessions.putIfAbsent(playerId, session) != null) {
            player.sendMessage("§eBạn đang nhập thông tin xác thực. Hãy gửi mật khẩu trong chat.");
            return false;
        }

        player.sendMessage(type == AuthFormType.REGISTER
                ? "§eNhập mật khẩu mới vào chat. Tin nhắn này sẽ bị ẩn, không ai khác nhìn thấy."
                : "§eNhập mật khẩu vào chat. Tin nhắn này sẽ bị ẩn, không ai khác nhìn thấy.");
        return true;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onAsyncChat(AsyncChatEvent event) {
        UUID playerId = event.getPlayer().getUniqueId();
        if (!sessions.containsKey(playerId)) {
            return;
        }

        // Cancel on the async event thread so the password is never broadcast.
        event.setCancelled(true);
        String input = PlainTextComponentSerializer.plainText().serialize(event.message());

        Bukkit.getScheduler().runTask(plugin, () -> acceptInput(playerId, input));
    }

    private void acceptInput(UUID playerId, String input) {
        InputSession session = sessions.get(playerId);
        Player player = Bukkit.getPlayer(playerId);
        if (session == null) {
            return;
        }
        if (player == null || !player.isOnline()) {
            clear(playerId);
            return;
        }

        if (input == null || input.isBlank()) {
            player.sendMessage("§cMật khẩu không được để trống. Hãy nhập lại.");
            prompt(player, session);
            return;
        }
        if (input.length() > MAX_PASSWORD_LENGTH) {
            player.sendMessage("§cMật khẩu không được dài quá 64 ký tự. Hãy nhập lại.");
            prompt(player, session);
            return;
        }

        char[] value = input.toCharArray();
        if (session.type == AuthFormType.LOGIN) {
            sessions.remove(playerId, session);
            try {
                coordinator.submitChat(player, AuthFormType.LOGIN, value, new char[0]);
            } finally {
                Arrays.fill(value, '\0');
            }
            return;
        }

        if (session.password == null) {
            session.password = value.clone();
            session.stage = InputStage.CONFIRM;
            Arrays.fill(value, '\0');
            player.sendMessage("§eNhập lại mật khẩu để xác nhận. Tin nhắn tiếp theo cũng được ẩn.");
            return;
        }

        boolean matches = Arrays.equals(session.password, value);
        if (!matches) {
            clearPassword(session);
            session.stage = InputStage.PASSWORD;
            Arrays.fill(value, '\0');
            player.sendMessage("§cMật khẩu xác nhận không khớp. Hãy nhập lại mật khẩu mới.");
            prompt(player, session);
            return;
        }

        char[] password = session.password;
        session.password = null;
        sessions.remove(playerId, session);
        try {
            coordinator.submitChat(player, AuthFormType.REGISTER, password, value);
        } finally {
            Arrays.fill(password, '\0');
            Arrays.fill(value, '\0');
        }
    }

    private void prompt(Player player, InputSession session) {
        player.sendMessage(session.type == AuthFormType.REGISTER
                ? "§eNhập mật khẩu mới vào chat."
                : "§eNhập mật khẩu vào chat.");
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        clear(event.getPlayer().getUniqueId());
    }

    public void clear(UUID playerId) {
        InputSession removed = sessions.remove(playerId);
        if (removed != null) {
            clearPassword(removed);
        }
    }

    public void clearAll() {
        for (UUID playerId : sessions.keySet()) {
            clear(playerId);
        }
    }

    private void clearPassword(InputSession session) {
        if (session.password != null) {
            Arrays.fill(session.password, '\0');
            session.password = null;
        }
    }

    private enum InputStage {
        PASSWORD,
        CONFIRM
    }

    private static final class InputSession {
        private final AuthFormType type;
        private InputStage stage = InputStage.PASSWORD;
        private char[] password;

        private InputSession(AuthFormType type) {
            this.type = type;
        }
    }
                  }
