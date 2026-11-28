
package vn.phuc.pscore.auth;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

public final class FloodgateFormProviderState {

    private final ConcurrentMap<UUID, Boolean> openForms =
            new ConcurrentHashMap<>();

    public boolean markOpen(UUID playerId) {
        return openForms.putIfAbsent(playerId, true) == null;
    }

    public boolean isOpen(UUID playerId) {
        return openForms.containsKey(playerId);
    }

    public void markClosed(UUID playerId) {
        openForms.remove(playerId);
    }

    public void clear() {
        openForms.clear();
    }
}
