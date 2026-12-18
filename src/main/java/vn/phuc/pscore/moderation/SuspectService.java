package vn.phuc.pscore.moderation;

import org.bukkit.entity.Player;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.cluster.ClusterFeatureModule;
import vn.phuc.pscore.cluster.ClusterId;
import vn.phuc.pscore.staff.OwnerIdentityService;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Persistent suspect evidence and review queues isolated by cluster. */
public final class SuspectService {

    public static final long DISMISS_MILLIS = 10L * 60L * 1_000L;
    private static final long EVIDENCE_RETENTION_MILLIS =
            30L * 24L * 60L * 60L * 1_000L;

    private final PSCore plugin;
    private final BanService banService;
    private final SuspectEvidenceRepository repository;
    private final Map<ClusterId, LinkedHashMap<UUID, SuspectEntry>> suspects =
            new EnumMap<>(ClusterId.class);
    private final Map<SuspectKey, DismissedSuspect> dismissed = new HashMap<>();
    private final Set<SuspectKey> autoBannedThisSession = new HashSet<>();

    private boolean enabled;

    public SuspectService(PSCore plugin, BanService banService) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.banService = Objects.requireNonNull(banService, "banService");
        this.repository = new SuspectEvidenceRepository(plugin.getDatabaseManager());
        for (ClusterId cluster : ClusterId.values()) {
            suspects.put(cluster, new LinkedHashMap<>());
        }
        reload();
        loadPersistedEvidence();
    }

    public void reload() {
        plugin.reloadConfig();
        enabled = plugin.getConfig().getBoolean("sus.enabled", true);
        restoreAllDismissed();
    }

    public boolean isEnabled() {
        return enabled;
    }

    /** Only the designated Owner UUID is exempt; OP and permissions do not grant immunity. */
    public boolean isExempt(Player player) {
        return player == null || OwnerIdentityService.isOwner(player.getUniqueId());
    }

    /** The active cluster is resolved at event time because this service loads before ClusterFeatureModule. */
    public ClusterId getCurrentCluster(Player player) {
        if (player == null || !player.isOnline()) {
            return null;
        }
        ClusterFeatureModule clusters = plugin.getFeature(ClusterFeatureModule.class);
        return clusters == null ? null : clusters.getCluster(player).orElse(null);
    }

    public double getDouble(String path, double fallback) {
        return plugin.getConfig().getDouble(path, fallback);
    }

    public int getInt(String path, int fallback) {
        return plugin.getConfig().getInt(path, fallback);
    }

    public void report(Player player, String reason, String detail, int weight) {
        if (!enabled || player == null || !player.isOnline() || isExempt(player)) {
            return;
        }

        ClusterId cluster = getCurrentCluster(player);
        if (cluster == null) {
            // Auth Lobby and players who have not selected a cluster are not scored.
            return;
        }

        restoreExpiredDismissals();
        UUID uuid = player.getUniqueId();
        SuspectKey key = new SuspectKey(cluster, uuid);
        if (dismissed.containsKey(key) || autoBannedThisSession.contains(key)) {
            return;
        }

        long now = System.currentTimeMillis();
        String safeReason = reason == null || reason.isBlank()
                ? "Dấu hiệu bất thường" : reason;
        String safeDetail = detail == null ? "" : detail;
        int safeWeight = Math.max(1, Math.min(10, weight));

        LinkedHashMap<UUID, SuspectEntry> clusterEntries = suspects.get(cluster);
        SuspectEntry entry = clusterEntries.computeIfAbsent(
                uuid,
                ignored -> new SuspectEntry(
                        uuid,
                        player.getName(),
                        player.getWorld().getName(),
                        now
                )
        );
        entry.addEvidence(
                player.getName(),
                player.getWorld().getName(),
                safeReason,
                safeDetail,
                safeWeight,
                now
        );

        try {
            repository.save(
                    cluster,
                    uuid,
                    player.getName(),
                    player.getWorld().getName(),
                    safeReason,
                    safeDetail,
                    safeWeight,
                    now
            );
        } catch (RuntimeException exception) {
            plugin.getLogger().severe(
                    "Không thể lưu bằng chứng Anti-Cheat của cụm "
                            + cluster.key() + ": " + exception.getMessage()
            );
        }

        evaluateAutoBan(player, cluster, entry, now);
    }

    private void loadPersistedEvidence() {
        long cutoff = System.currentTimeMillis() - EVIDENCE_RETENTION_MILLIS;
        try {
            repository.deleteOlderThan(cutoff);
            for (SuspectEvidenceRepository.EvidenceRecord record : repository.loadRecent(cutoff)) {
                ClusterId cluster = ClusterId.fromKey(record.clusterId());
                if (cluster == null || OwnerIdentityService.isOwner(record.uuid())) {
                    // 'legacy' rows are retained in SQLite but are not attributed
                    // to either cluster because their origin cannot be proven.
                    continue;
                }
                SuspectEntry entry = suspects.get(cluster).computeIfAbsent(
                        record.uuid(),
                        ignored -> new SuspectEntry(
                                record.uuid(),
                                record.name(),
                                record.world(),
                                record.detectedAt()
                        )
                );
                entry.addEvidence(
                        record.name(),
                        record.world(),
                        record.reason(),
                        record.detail(),
                        record.weight(),
                        record.detectedAt()
                );
            }
        } catch (RuntimeException exception) {
            plugin.getLogger().severe(
                    "Không thể khôi phục dữ liệu /sus theo cụm: "
                            + exception.getMessage()
            );
        }
    }

    private void evaluateAutoBan(
            Player player,
            ClusterId cluster,
            SuspectEntry entry,
            long now
    ) {
        if (!plugin.getConfig().getBoolean("sus.auto-ban.enabled", true)) {
            return;
        }

        int scoreRequired = plugin.getConfig().getInt("sus.auto-ban.minimum-score", 30);
        int checksRequired = plugin.getConfig().getInt(
                "sus.auto-ban.minimum-distinct-checks", 3);
        int evidenceRequired = plugin.getConfig().getInt(
                "sus.auto-ban.minimum-evidence", 8);
        if (entry.score() < scoreRequired
                || entry.distinctChecks() < checksRequired
                || entry.evidenceCount() < evidenceRequired
                || OwnerIdentityService.isOwner(player.getUniqueId())) {
            return;
        }

        SuspectKey key = new SuspectKey(cluster, player.getUniqueId());
        if (!autoBannedThisSession.add(key)) {
            return;
        }

        String reason = "PSCore Anti-Cheat [" + cluster.displayName()
                + "]: nhiều bằng chứng độc lập (" + entry.distinctChecks()
                + " loại kiểm tra, " + entry.evidenceCount()
                + " bằng chứng, điểm " + entry.score() + ")";
        long durationHours = plugin.getConfig().getLong("sus.auto-ban.duration-hours", 0L);
        Long expiry = durationHours <= 0
                ? null : now + durationHours * 60L * 60L * 1_000L;

        try {
            // Ban records remain global, while the threshold/evidence score is cluster-local.
            banService.ban(new PlayerBan(
                    player.getUniqueId(),
                    player.getName(),
                    null,
                    "PSCore Anti-Cheat",
                    reason,
                    now,
                    expiry
            ));
            plugin.getLogger().warning(
                    "Auto-ban Anti-Cheat [" + cluster.key() + "]: "
                            + player.getName() + " (" + player.getUniqueId()
                            + "), score=" + entry.score()
            );
        } catch (RuntimeException exception) {
            autoBannedThisSession.remove(key);
            plugin.getLogger().severe(
                    "Không thể áp dụng Auto-Ban cho " + player.getName()
                            + ": " + exception.getMessage()
            );
        }
    }

    public List<SuspectEntry> getSuspects(ClusterId cluster) {
        if (cluster == null) {
            return List.of();
        }
        restoreExpiredDismissals();
        List<SuspectEntry> result = new ArrayList<>(suspects.get(cluster).values());
        result.sort(Comparator.comparingInt(SuspectEntry::score).reversed()
                .thenComparing(Comparator.comparingLong(
                        SuspectEntry::lastDetectedAt).reversed()));
        return List.copyOf(result);
    }

    public SuspectEntry find(ClusterId cluster, UUID playerId) {
        if (cluster == null || playerId == null) {
            return null;
        }
        restoreExpiredDismissals();
        return suspects.get(cluster).get(playerId);
    }

    public boolean dismiss(ClusterId cluster, UUID playerId) {
        if (cluster == null || playerId == null) {
            return false;
        }
        LinkedHashMap<UUID, SuspectEntry> entries = suspects.get(cluster);
        SuspectEntry entry = entries.remove(playerId);
        if (entry == null) {
            return false;
        }
        dismissed.put(
                new SuspectKey(cluster, playerId),
                new DismissedSuspect(entry, System.currentTimeMillis() + DISMISS_MILLIS)
        );
        return true;
    }

    public int getDismissedCount(ClusterId cluster) {
        restoreExpiredDismissals();
        if (cluster == null) {
            return 0;
        }
        return (int) dismissed.keySet().stream()
                .filter(key -> key.cluster() == cluster)
                .count();
    }

    public void removeOfflineDismissals() {
        restoreExpiredDismissals();
    }

    private void restoreExpiredDismissals() {
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<SuspectKey, DismissedSuspect>> iterator =
                dismissed.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<SuspectKey, DismissedSuspect> item = iterator.next();
            if (item.getValue().expiresAtMillis() <= now) {
                suspects.get(item.getKey().cluster()).putIfAbsent(
                        item.getKey().playerId(), item.getValue().entry());
                iterator.remove();
            }
        }
    }

    private void restoreAllDismissed() {
        for (Map.Entry<SuspectKey, DismissedSuspect> item : dismissed.entrySet()) {
            suspects.get(item.getKey().cluster()).putIfAbsent(
                    item.getKey().playerId(), item.getValue().entry());
        }
        dismissed.clear();
    }

    private record SuspectKey(ClusterId cluster, UUID playerId) { }

    private record DismissedSuspect(SuspectEntry entry, long expiresAtMillis) { }
            }
