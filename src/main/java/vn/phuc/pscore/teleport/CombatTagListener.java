package vn.phuc.pscore.teleport;

import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.projectiles.ProjectileSource;
import vn.phuc.pscore.PSCore;

import java.util.Locale;
import java.util.Set;

public final class CombatTagListener
        implements PSCore.FeatureModule, Listener {

    private static final Set<String> BLOCKED_COMMANDS = Set.of(
            "home",
            "tpa",
            "tpaccept",
            "rtp",
            "tp",
            "teleport"
    );

    private PSCore plugin;
    private CombatTagService combatTagService;
    private TeleportCountdownService countdownService;

    public CombatTagListener() {
    }

    @Override
    public void enable(PSCore plugin) {
        this.plugin = plugin;

        TeleportListener teleportListener =
                plugin.requireFeature(TeleportListener.class);

        countdownService =
                teleportListener.getCountdownService();

        combatTagService = new CombatTagService(plugin);
        combatTagService.start();

        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    @EventHandler(
            priority = EventPriority.HIGH,
            ignoreCancelled = true
    )
    public void onPlayerDamage(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) {
            return;
        }

        if (event.getFinalDamage() <= 0.0) {
            return;
        }

        Player attacker = findPlayerAttacker(event.getDamager());

        if (attacker == null
                || attacker.getUniqueId().equals(victim.getUniqueId())) {
            return;
        }

        countdownService.cancel(
                attacker,
                "Bạn đã tham gia chiến đấu."
        );

        countdownService.cancel(
                victim,
                "Bạn đã bị tấn công."
        );

        combatTagService.tag(attacker, victim);
    }

    private Player findPlayerAttacker(Entity damager) {
        if (damager instanceof Player player) {
            return player;
        }

        if (!(damager instanceof Projectile projectile)) {
            return null;
        }

        ProjectileSource shooter = projectile.getShooter();

        if (shooter instanceof Player player) {
            return player;
        }

        return null;
    }

    @EventHandler(
            priority = EventPriority.HIGHEST,
            ignoreCancelled = true
    )
    public void onCommand(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();

        if (!combatTagService.isTagged(player.getUniqueId())) {
            return;
        }

        String message = event.getMessage();

        if (message == null || !message.startsWith("/")) {
            return;
        }

        String[] parts = message.substring(1)
                .trim()
                .split("\\s+", 2);

        if (parts.length == 0 || parts[0].isBlank()) {
            return;
        }

        String commandName = parts[0].toLowerCase(Locale.ROOT);

        int namespaceSeparator = commandName.lastIndexOf(':');

        if (namespaceSeparator >= 0) {
            commandName = commandName.substring(
                    namespaceSeparator + 1
            );
        }

        if (!BLOCKED_COMMANDS.contains(commandName)) {
            return;
        }

        event.setCancelled(true);

        long remaining = combatTagService.getRemainingSeconds(
                player.getUniqueId()
        );

        player.sendMessage(
                "§cBạn đang trong trạng thái chiến đấu. "
                        + "Không thể dùng lệnh dịch chuyển."
        );
        player.sendMessage(
                "§7Thời gian còn lại: §f" + remaining + " giây."
        );
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        combatTagService.handleQuit(event.getPlayer());
    }

    public CombatTagService getCombatTagService() {
        if (combatTagService == null) {
            throw new IllegalStateException(
                    "CombatTagListener has not been enabled."
            );
        }

        return combatTagService;
    }

    @Override
    public void disable() {
        if (combatTagService != null) {
            combatTagService.shutdown();
            combatTagService = null;
        }

        countdownService = null;
    }
        }
