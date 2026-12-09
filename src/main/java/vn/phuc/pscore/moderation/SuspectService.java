package vn.phuc.pscore.moderation;

import org.bukkit.entity.Player;
import vn.phuc.pscore.PSCore;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Tracks evidence without automatically punishing suspected players. */
public final class SuspectService {

    public static final long DISMISS_MILLIS = 30L * 60L * 1_000L;

    private final PSCore plugin;

    private final Map<UUID, SuspectEntry> suspects =
            new LinkedHashMap<>();

    private final Map<UUID, Long> dismissedUntil = new HashMap<>();

    private boolean enabled;

    public SuspectService(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        reload();
    }

    public void reload() {
        plugin.reloadConfig();
        enabled = plugin.getConfig().getBoolean("sus.enabled", true);
    }

    public boolean isEnabled() {
        return enabled;
    }

    public double getDouble(String path, double fallback) {
        return plugin.getConfig().getDouble(path, fallback);
    }

    public int getInt(String path, int fallback) {
        return plugin.getConfig().getInt(path, fallback);
    }

    public void report(
            Player player,
            String reason,
            String detail,
            int weight
    ) {
        if (!enabled
                || player == null
                || !player.isOnline()
                || player.hasPermission("pscore.sus.bypass")) {
            return;
        }

        long now = System.currentTimeMillis();

        Long until = dismissedUntil.get(player.getUniqueId());

        if (until != null) {
            if (now < until) {
                return;
            }

            dismissedUntil.remove(player.getUniqueId());
        }

        SuspectEntry entry = suspects.computeIfAbsent(
                player.getUniqueId(),
                ignored -> new SuspectEntry(
                        player.getUniqueId(),
                        player.getName(),
                        player.getWorld().getName(),
                        now
                )
        );

        entry.addEvidence(
                player.getName(),
                player.getWorld().getName(),
                reason,
                detail,
                weight,
                now
        );
    }

    public List<SuspectEntry> getSuspects() {
        List<SuspectEntry> result =
                new ArrayList<>(suspects.values());

        result.sort(
                Comparator.comparingInt(SuspectEntry::score).reversed()
                        .thenComparing(
                                Comparator.comparingLong(
                                        SuspectEntry::lastDetectedAt
                                ).reversed()
                        )
        );

        return List.copyOf(result);
    }

    public SuspectEntry find(UUID playerId) {
        return suspects.get(playerId);
    }

    public boolean dismiss(UUID playerId) {
        if (playerId == null || suspects.remove(playerId) == null) {
            return false;
        }

        dismissedUntil.put(
                playerId,
                System.currentTimeMillis() + DISMISS_MILLIS
        );

        return true;
    }

    public void removeOfflineDismissals() {
        long now = System.currentTimeMillis();

        dismissedUntil.entrySet().removeIf(
                entry -> entry.getValue() <= now
        );
    }

    public int getDismissedCount() {
        removeOfflineDismissals();
        return dismissedUntil.size();
    }
  }
