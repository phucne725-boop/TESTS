package vn.phuc.pscore.teleport;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.projectiles.ProjectileSource;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.cluster.ClusterFeatureModule;
import vn.phuc.pscore.cluster.ClusterId;
import vn.phuc.pscore.sound.SoundCue;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

public final class CombatTagListener
        implements PSCore.FeatureModule, Listener {

    private static final Set<String> BLOCKED_COMMANDS = Set.of(
            "home",
            "spawn",
            "back",
            "tpa",
            "tpaccept",
            "tpahere",
            "rtp",
            "tp",
            "tphere",
            "stafftp",
            "stafftphere",
            "ghost",
            "teleport"
    );

    private PSCore plugin;
    private CombatTagService combatTagService;
    private TeleportCountdownService countdownService;

    @Override
    public void enable(PSCore plugin) {
        this.plugin = plugin;

        TeleportListener teleportListener =
                plugin.requireFeature(TeleportListener.class);

        countdownService =
                teleportListener.getCountdownService();

        combatTagService = new CombatTagService(plugin);
        combatTagService.start();

        Bukkit.getPluginManager().registerEvents(
                this,
                plugin
        );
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

        Player attacker = findPlayerAttacker(
                event.getDamager()
        );

        if (attacker == null
                || attacker.getUniqueId().equals(
                        victim.getUniqueId()
                )) {
            return;
        }

        if (plugin.getConfig().getBoolean("combat.survival-only", true)) {
            ClusterFeatureModule clusters = plugin.getFeature(ClusterFeatureModule.class);
            if (clusters == null
                    || clusters.getCluster(attacker).orElse(null) != ClusterId.SURVIVAL
                    || clusters.getCluster(victim).orElse(null) != ClusterId.SURVIVAL) {
                return;
            }
        }

        if (plugin.getConfig().getBoolean(
                "teleport.cancel-in-combat",
                true
        )) {
            countdownService.cancel(
                    attacker,
                    "Bạn đã tham gia chiến đấu."
            );

            countdownService.cancel(
                    victim,
                    "Bạn đã bị tấn công."
            );
        }

        combatTagService.tag(attacker, victim);

        plugin.getSoundService().play(
                attacker,
                SoundCue.COMBAT_START
        );

        plugin.getSoundService().play(
                victim,
                SoundCue.COMBAT_START
        );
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

        if (!combatTagService.isTagged(
                player.getUniqueId()
        )) {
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

        String commandName = parts[0].toLowerCase(
                Locale.ROOT
        );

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
                "§7Thời gian còn lại: §f"
                        + remaining
                        + " giây."
        );

        plugin.getSoundService().play(
                player,
                SoundCue.FAILURE
        );
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();

        combatTagService.handleQuit(player).ifPresent(penalty -> {
            try {
                dropInventory(player);
            } catch (RuntimeException exception) {
                plugin.getLogger().warning(
                        "Could not drop all items for combat-logging "
                                + "player " + penalty.playerName()
                                + ": " + exception.getMessage()
                );
            }

            boolean statisticsUpdated = recordCombatLog(penalty, player.getLocation());
            UUID killerId = penalty.lastAttackerId();

            if (killerId == null) {
                return;
            }

            Player killer = Bukkit.getPlayer(killerId);

            if (killer == null) {
                return;
            }

            killer.sendMessage(
                    statisticsUpdated
                            ? "§aĐối thủ đã thoát khi đang chiến đấu. "
                                    + "Bạn được tính §e+1 Kill§a."
                            : "§eĐối thủ đã thoát khi đang chiến đấu, "
                                    + "nhưng thống kê Kill chưa lưu được."
            );

            plugin.getSoundService().play(
                    killer,
                    statisticsUpdated
                            ? SoundCue.SUCCESS
                            : SoundCue.FAILURE
            );
        });
    }

    private void dropInventory(Player player) {
        PlayerInventory inventory = player.getInventory();
        List<ItemStack> drops = new ArrayList<>();

        collect(inventory.getStorageContents(), drops);
        collect(inventory.getArmorContents(), drops);
        collect(inventory.getExtraContents(), drops);

        Location location = player.getLocation().clone();

        inventory.clear();
        inventory.setArmorContents(new ItemStack[4]);
        inventory.setExtraContents(new ItemStack[1]);

        for (ItemStack item : drops) {
            player.getWorld().dropItemNaturally(
                    location,
                    item
            );
        }
    }

    private void collect(
            ItemStack[] contents,
            List<ItemStack> drops
    ) {
        if (contents == null) {
            return;
        }

        for (ItemStack item : contents) {
            if (item == null
                    || item.getType().isAir()
                    || item.getAmount() <= 0) {
                continue;
            }

            drops.add(item.clone());
        }
    }

    private boolean recordCombatLog(
            CombatTagService.CombatLogQuit penalty,
            Location deathLocation
    ) {
        boolean statisticsUpdated;

        try {
            plugin.getStatisticsManager().recordCombatLogDeath(
                    penalty.playerId(),
                    penalty.lastAttackerId()
            );

            statisticsUpdated = true;

        } catch (RuntimeException exception) {
            statisticsUpdated = false;

            plugin.getLogger().warning(
                    "Could not update combat-log statistics for "
                            + penalty.playerName()
                            + ": " + exception.getMessage()
            );
        }

        Bukkit.getPluginManager().callEvent(
                new CombatLogDeathEvent(
                        penalty.playerId(),
                        penalty.playerName(),
                        penalty.lastAttackerId(),
                        penalty.lastAttackerName(),
                        penalty.occurredAtMillis(),
                        deathLocation
                )
        );

        return statisticsUpdated;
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
        plugin = null;
    }
    }
