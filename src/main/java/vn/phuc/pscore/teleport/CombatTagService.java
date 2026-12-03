package vn.phuc.pscore.teleport;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import vn.phuc.pscore.PSCore;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public final class CombatTagService {

    private final PSCore plugin;
    private final Map<UUID, CombatState> combatStates = new HashMap<>();

    private BukkitTask expiryTask;

    public CombatTagService(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin);
    }

    public void start() {
        if (expiryTask != null) {
            return;
        }

        expiryTask = Bukkit.getScheduler().runTaskTimer(
                plugin,
                this::expireTags,
                20L,
                20L
        );
    }

    public void tag(Player first, Player second) {
        Objects.requireNonNull(first);
        Objects.requireNonNull(second);

        if (first.getUniqueId().equals(second.getUniqueId())) {
            return;
        }

        int duration = Math.max(
                1,
                plugin.getConfigManager().getCombatDurationSeconds()
        );

        long expiresAt =
                System.currentTimeMillis() + duration * 1000L;

        boolean firstWasTagged = isTagged(first.getUniqueId());
        boolean secondWasTagged = isTagged(second.getUniqueId());

        combatStates.put(
                first.getUniqueId(),
                new CombatState(expiresAt, second.getName())
        );

        combatStates.put(
                second.getUniqueId(),
                new CombatState(expiresAt, first.getName())
        );

        if (!firstWasTagged) {
            first.sendMessage(
                    "§cBạn đã vào trạng thái chiến đấu với §f"
                            + second.getName()
                            + "§c. Thời gian: §f"
                            + duration + " giây."
            );
        }

        if (!secondWasTagged) {
            second.sendMessage(
                    "§cBạn đã vào trạng thái chiến đấu với §f"
                            + first.getName()
                            + "§c. Thời gian: §f"
                            + duration + " giây."
            );
        }
    }

    public boolean isTagged(UUID playerId) {
        Objects.requireNonNull(playerId);

        CombatState state = combatStates.get(playerId);

        if (state == null) {
            return false;
        }

        if (state.expiresAtMillis() <= System.currentTimeMillis()) {
            combatStates.remove(playerId);
            return false;
        }

        return true;
    }

    public long getRemainingSeconds(UUID playerId) {
        Objects.requireNonNull(playerId);

        CombatState state = combatStates.get(playerId);

        if (state == null) {
            return 0L;
        }

        long remaining =
                state.expiresAtMillis() - System.currentTimeMillis();

        if (remaining <= 0L) {
            combatStates.remove(playerId);
            return 0L;
        }

        return (remaining + 999L) / 1000L;
    }

    public void handleQuit(Player player) {
        Objects.requireNonNull(player);

        CombatState removed =
                combatStates.remove(player.getUniqueId());

        if (removed != null
                && removed.expiresAtMillis() > System.currentTimeMillis()) {
            plugin.getLogger().info(
                    player.getName()
                            + " left while combat-tagged."
            );
        }
    }

    private void expireTags() {
        long now = System.currentTimeMillis();

        var iterator = combatStates.entrySet().iterator();

        while (iterator.hasNext()) {
            Map.Entry<UUID, CombatState> entry = iterator.next();

            if (entry.getValue().expiresAtMillis() > now) {
                continue;
            }

            iterator.remove();

            Player player = Bukkit.getPlayer(entry.getKey());

            if (player != null) {
                player.sendMessage(
                        "§aBạn đã thoát trạng thái chiến đấu."
                );
            }
        }
    }

    public void shutdown() {
        if (expiryTask != null) {
            expiryTask.cancel();
            expiryTask = null;
        }

        combatStates.clear();
    }

    private record CombatState(
            long expiresAtMillis,
            String opponentName
    ) {
    }
}
