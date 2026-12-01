package vn.phuc.pscore.sell.menu;

import org.bukkit.Material;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

public final class SellMenuSession {

    private final UUID playerId;
    private final Map<Material, Integer> selected =
            new EnumMap<>(Material.class);

    private int page;
    private SellMenuType type = SellMenuType.LIST;

    public SellMenuSession(UUID playerId) {
        this.playerId = playerId;
    }

    public UUID getPlayerId() {
        return playerId;
    }

    public int getPage() {
        return page;
    }

    public void setPage(int page) {
        this.page = Math.max(0, page);
    }

    public void nextPage(int totalPages) {
        if (page + 1 < totalPages) {
            page++;
        }
    }

    public void previousPage() {
        page = Math.max(0, page - 1);
    }

    public SellMenuType getType() {
        return type;
    }

    public void setType(SellMenuType type) {
        this.type = type;
    }

    public void select(Material material, int amount) {
        if (material == null || material.isAir() || amount <= 0) {
            return;
        }
        selected.put(material, amount);
    }

    public Map<Material, Integer> getSelected() {
        return Collections.unmodifiableMap(
                new EnumMap<>(selected)
        );
    }

    public void clearSelection() {
        selected.clear();
    }
}
