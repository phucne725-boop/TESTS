package vn.phuc.pscore.teleport;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import vn.phuc.pscore.PSCore;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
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

    /**
     * Tags both participants, but only records the actual attacker as the
     * victim's last attacker. The attacker's previous last-attacker value is
     * preserved until that player is hit by somebody else.
     */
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

        long expiresAt = System.currentTimeMillis() + duration * 1000L;

        CombatState attackerPrevious = activeState(attacker.getUniqueId());
        CombatState victimPrevious = activeState(victim.getUniqueId());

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
                            + duration + " giây."
            );
        }

        if (victimPrevious == null) {
            victim.sendMessage(
                    "§cBạn đã vào trạng thái chiến đấu với §f"
                            + attacker.getName()
                            + "§c. Thời gian: §f"
                            + duration + " giây."
            );
        }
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

        return (remaining + 999L) / 1000L;
    }

    /**
     * Removes the quitting player's tag and returns the last player who
     * actually damaged them during the active combat period.
     */
    public Optional<CombatLogQuit> handleQuit(Player player) {
        Objects.requireNonNull(player);

        UUID playerId = player.getUniqueId();
        CombatState state = activeState(playerId);
        combatStates.remove(playerId);

        if (state == null) {
            return Optional.empty();
        }

        return Optional.of(new CombatLogQuit(
                playerId,
                player.getName(),
                state.lastAttackerId(),
                state.lastAttackerName(),
                System.currentTimeMillis()
        ));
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
