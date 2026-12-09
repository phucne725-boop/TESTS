package vn.phuc.pscore.moderation;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import vn.phuc.pscore.PSCore;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Optional;
import java.util.Objects;
import java.util.UUID;

/** Applies persistent bans before a player is allowed into the server. */
public final class BanService implements Listener {

    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern(
                    "dd/MM/yyyy HH:mm:ss",
                    Locale.ROOT
            ).withZone(ZoneId.of("Asia/Ho_Chi_Minh"));

    private final PSCore plugin;
    private final PlayerBanRepository repository;

    public BanService(
            PSCore plugin,
            PlayerBanRepository repository
    ) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.repository = Objects.requireNonNull(repository, "repository");
    }

    public void ban(PlayerBan ban) {
        repository.save(ban);

        Player online = Bukkit.getPlayer(ban.playerId());

        if (online != null && online.isOnline()) {
            online.kickPlayer(buildKickMessage(ban));
        }
    }

    /** Removes a ban by UUID. */
    public Optional<PlayerBan> unban(UUID playerId) {
        Optional<PlayerBan> existing = repository.find(playerId);

        if (existing.isEmpty()) {
            return Optional.empty();
        }

        return repository.delete(playerId)
                ? existing
                : Optional.empty();
    }

    /** Removes a ban by the player name stored when the ban was issued. */
    public Optional<PlayerBan> unbanByName(String playerName) {
        Optional<PlayerBan> existing = repository.findByName(playerName);

        if (existing.isEmpty()) {
            return Optional.empty();
        }

        return unban(existing.get().playerId());
    }

    public boolean unbanExpired(UUID playerId, long nowMillis) {
        PlayerBan ban = repository.find(playerId).orElse(null);

        return ban != null
                && !ban.isActive(nowMillis)
                && repository.delete(playerId);
    }

    @EventHandler
    public void onPreLogin(AsyncPlayerPreLoginEvent event) {
        try {
            PlayerBan ban = repository.find(event.getUniqueId())
                    .orElse(null);

            if (ban == null) {
                return;
            }

            long now = System.currentTimeMillis();

            if (!ban.isActive(now)) {
                repository.delete(event.getUniqueId());
                return;
            }

            event.disallow(
                    AsyncPlayerPreLoginEvent.Result.KICK_BANNED,
                    buildKickMessage(ban)
            );

        } catch (RuntimeException exception) {
            plugin.getLogger().severe(
                    "Could not validate ban for " + event.getName()
                            + ": " + exception.getMessage()
            );

            event.disallow(
                    AsyncPlayerPreLoginEvent.Result.KICK_OTHER,
                    "§cKhông thể xác minh trạng thái cấm. Vui lòng thử lại sau."
            );
        }
    }

    public String buildKickMessage(PlayerBan ban) {
        String expiry = ban.expiresAtMillis() == null
                ? "Vĩnh viễn"
                : DATE_FORMAT.format(
                        Instant.ofEpochMilli(ban.expiresAtMillis())
                );

        return "§c§lBẠN ĐÃ BỊ CẤM KHỎI PS-SMP\n"
                + "§7Lý do: §f" + ban.reason() + "\n"
                + "§7Người ban: §f" + ban.bannedByName() + "\n"
                + "§7Thời hạn: §f" + expiry;
    }
}
