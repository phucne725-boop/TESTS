package vn.phuc.pscore.tool;

import org.bukkit.NamespacedKey;
import org.bukkit.plugin.Plugin;

public final class SpecialToolKeys {

    private final NamespacedKey toolType;
    private final NamespacedKey expiresAt;
    private final NamespacedKey toolId;

    public SpecialToolKeys(Plugin plugin) {
        this.toolType = new NamespacedKey(plugin, "special_tool_type");
        this.expiresAt = new NamespacedKey(plugin, "special_tool_expires_at");
        this.toolId = new NamespacedKey(plugin, "special_tool_id");
    }

    public NamespacedKey toolType() {
        return toolType;
    }

    public NamespacedKey expiresAt() {
        return expiresAt;
    }

    public NamespacedKey toolId() {
        return toolId;
    }
}
