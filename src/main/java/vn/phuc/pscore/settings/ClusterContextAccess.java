package vn.phuc.pscore.settings;

import vn.phuc.pscore.cluster.ClusterId;

import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/** Thread-safe current-cluster context for settings accessed by command and async chat handlers. */
public final class ClusterContextAccess {

    private static final ConcurrentMap<UUID, ClusterId> CURRENT =
            new ConcurrentHashMap<>();

    private ClusterContextAccess() {
    }

    public static void set(UUID playerId, ClusterId cluster) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(cluster, "cluster");
        CURRENT.put(playerId, cluster);
    }

    public static ClusterId get(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");
        return CURRENT.getOrDefault(playerId, ClusterId.ECO);
    }

    public static String clusterKey(UUID playerId) {
        return get(playerId).key();
    }

    public static void clear(UUID playerId) {
        if (playerId != null) {
            CURRENT.remove(playerId);
        }
    }

    public static void clearAll() {
        CURRENT.clear();
    }
}
