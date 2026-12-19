package vn.phuc.pscore.teleport;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.sound.SoundCue;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public final class CombatTagService {

    private final PSCore plugin;

    private final Map<UUID, CombatState> combatStates =
            new HashMap<>();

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
                this::tickCombatStates,
                1L,
                20L
        );
    }

    /** Tags both participants, preserving the attacker's actual last attacker. */
    public void tag(Player attacker, Player victim) {
        Objects.requireNonNull(attacker);
        Objects.requireNonNull(victim);

        if (attacker.getUniqueId().equals(victim.getUniqueId())) {
            return;
        }

        int duration = Math.max(
                1,
                plugin.getConfigManager().getCombatDurationSeconds()
        );

        long expiresAt =
                System.currentTimeMillis() + duration * 1_000L;

        CombatState attackerPrevious =
                activeState(attacker.getUniqueId());

        CombatState victimPrevious =
                activeState(victim.getUniqueId());

        combatStates.put(
                attacker.getUniqueId(),
                new CombatState(
                        expiresAt,
                        attackerPrevious == null
                                ? null
                                : attackerPrevious.lastAttackerId(),
                        attackerPrevious == null
                                ? null
                                : attackerPrevious.lastAttackerName()
                )
        );

        combatStates.put(
                victim.getUniqueId(),
                new CombatState(
                        expiresAt,
                        attacker.getUniqueId(),
                        attacker.getName()
                )
        );

        if (attackerPrevious == null) {
            attacker.sendMessage(
                    "§cBạn đã vào trạng thái chiến đấu với §f"
                            + victim.getName()
                            + "§c. Thời gian: §f"
                            + duration
                            + " giây."
            );
        }

        if (victimPrevious == null) {
            victim.sendMessage(
                    "§cBạn đã vào trạng thái chiến đấu với §f"
                            + attacker.getName()
                            + "§c. Thời gian: §f"
                            + duration
                            + " giây."
            );
        }

        updateHud(attacker, duration);
        updateHud(victim, duration);
    }

    public boolean isTagged(UUID playerId) {
        Objects.requireNonNull(playerId);
        return activeState(playerId) != null;
    }

    public long getRemainingSeconds(UUID playerId) {
        Objects.requireNonNull(playerId);

        CombatState state = activeState(playerId);

        if (state == null) {
            return 0L;
        }

        long remaining =
                state.expiresAtMillis() - System.currentTimeMillis();

        return Math.max(
                0L,
                (remaining + 999L) / 1_000L
        );
    }

    /** Removes the quitting player's tag and returns their last actual attacker. */
    public Optional<CombatLogQuit> handleQuit(Player player) {
        Objects.requireNonNull(player);

        UUID playerId = player.getUniqueId();

        CombatState state = activeState(playerId);

        combatStates.remove(playerId);
        clearHud(player);

        if (state == null) {
            return Optional.empty();
        }

        return Optional.of(
                new CombatLogQuit(
                        playerId,
                        player.getName(),
                        state.lastAttackerId(),
                        state.lastAttackerName(),
                        System.currentTimeMillis()
                )
        );
    }

    private CombatState activeState(UUID playerId) {
        CombatState state = combatStates.get(playerId);

        if (state == null) {
            return null;
        }

        if (state.expiresAtMillis() <= System.currentTimeMillis()) {
            combatStates.remove(playerId);
            return null;
        }

        return state;
    }

    private void tickCombatStates() {
        long now = System.currentTimeMillis();

        var iterator = combatStates.entrySet().iterator();

        while (iterator.hasNext()) {
            Map.Entry<UUID, CombatState> entry = iterator.next();

            long remainingMillis =
                    entry.getValue().expiresAtMillis() - now;

            Player player = Bukkit.getPlayer(entry.getKey());

            if (remainingMillis <= 0L) {
                iterator.remove();

                if (player != null && player.isOnline()) {
                    clearHud(player);

                    player.sendMessage(
                            "§aBạn đã thoát trạng thái chiến đấu."
                    );

                    plugin.getSoundService().play(
                            player,
                            SoundCue.COMBAT_END
                    );
                }

                continue;
            }

            if (player != null && player.isOnline()) {
                updateHud(
                        player,
                        (remainingMillis + 999L) / 1_000L
                );
            }
        }
    }

    private void updateHud(
            Player player,
            long remainingSeconds
    ) {
        player.sendActionBar(
                Component.text(
                        "⚔ Combat: " + remainingSeconds + "s",
                        NamedTextColor.RED
                )
        );
    }

    private void clearHud(Player player) {
        player.sendActionBar(Component.empty());
    }

    public void shutdown() {
        if (expiryTask != null) {
            expiryTask.cancel();
            expiryTask = null;
        }

        for (UUID playerId : combatStates.keySet()) {
            Player player = Bukkit.getPlayer(playerId);

            if (player != null && player.isOnline()) {
                clearHud(player);
            }
        }

        combatStates.clear();
    }

    public record CombatLogQuit(
            UUID playerId,
            String playerName,
            UUID lastAttackerId,
            String lastAttackerName,
            long occurredAtMillis
    ) {
        public CombatLogQuit {
            Objects.requireNonNull(playerId, "playerId");
            Objects.requireNonNull(playerName, "playerName");

            if (occurredAtMillis < 0L) {
                throw new IllegalArgumentException(
                        "Invalid combat-log timestamp."
                );
            }

            if (lastAttackerId == null) {
                lastAttackerName = null;
            }
        }
    }

    private record CombatState(
            long expiresAtMillis,
            UUID lastAttackerId,
            String lastAttackerName
    ) {
    }
}
