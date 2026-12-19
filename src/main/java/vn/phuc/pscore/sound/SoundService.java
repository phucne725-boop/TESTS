package vn.phuc.pscore.sound;

import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.settings.ClusterContextAccess;

import java.util.Locale;
import java.util.Objects;

/** Sound preferences are independent per cluster, while the global server toggle remains global. */
public final class SoundService {

    private final PSCore plugin;
    private final NamespacedKey legacyPlayerEnabledKey;
    private final NamespacedKey legacyOrderNotificationsKey;

    public SoundService(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin);
        this.legacyPlayerEnabledKey = new NamespacedKey(plugin, "sounds-enabled");
        this.legacyOrderNotificationsKey = new NamespacedKey(
                plugin,
                "order-delivery-notifications"
        );
    }

    public void play(Player player, SoundCue cue) {
        Objects.requireNonNull(player);
        Objects.requireNonNull(cue);

        if (!player.isOnline() || !isEnabled(player)) {
            return;
        }

        String configuredSound = plugin.getConfig().getString(
                "sounds.events." + cue.getConfigKey(),
                cue.getDefaultSound()
        );
        Sound sound = resolveSound(configuredSound, cue.getDefaultSound());
        float globalVolume = (float) plugin.getConfig().getDouble(
                "sounds.volume",
                0.8
        );
        float volume = clamp(globalVolume, 0.0f, 4.0f);
        float pitch = clamp(cue.getDefaultPitch(), 0.5f, 2.0f);

        if (volume <= 0.0f) {
            return;
        }

        player.playSound(player.getLocation(), sound, volume, pitch);
    }

    public boolean isEnabled(Player player) {
        Objects.requireNonNull(player);
        return plugin.getConfig().getBoolean("sounds.enabled", true)
                && isPlayerEnabled(player);
    }

    /** Returns the sound preference for the player's active cluster. */
    public boolean isPlayerEnabled(Player player) {
        Objects.requireNonNull(player);
        return readClusterPreference(
                player,
                new NamespacedKey(
                        plugin,
                        "sounds-enabled-" + ClusterContextAccess.clusterKey(player.getUniqueId())
                ),
                legacyPlayerEnabledKey
        );
    }

    public void setPlayerEnabled(Player player, boolean enabled) {
        Objects.requireNonNull(player);
        player.getPersistentDataContainer().set(
                new NamespacedKey(
                        plugin,
                        "sounds-enabled-" + ClusterContextAccess.clusterKey(player.getUniqueId())
                ),
                PersistentDataType.BYTE,
                (byte) (enabled ? 1 : 0)
        );
    }

    public boolean isOrderNotificationsEnabled(Player player) {
        Objects.requireNonNull(player);
        return readClusterPreference(
                player,
                new NamespacedKey(
                        plugin,
                        "order-delivery-notifications-"
                                + ClusterContextAccess.clusterKey(player.getUniqueId())
                ),
                legacyOrderNotificationsKey
        );
    }

    public boolean toggleOrderNotifications(Player player) {
        boolean enabled = !isOrderNotificationsEnabled(player);
        player.getPersistentDataContainer().set(
                new NamespacedKey(
                        plugin,
                        "order-delivery-notifications-"
                                + ClusterContextAccess.clusterKey(player.getUniqueId())
                ),
                PersistentDataType.BYTE,
                (byte) (enabled ? 1 : 0)
        );
        return enabled;
    }

    /** Lazy migration: copy an old global PDC preference to this cluster only once. */
    private boolean readClusterPreference(
            Player player,
            NamespacedKey clusterKey,
            NamespacedKey legacyKey
    ) {
        PersistentDataContainer container = player.getPersistentDataContainer();
        Byte stored = container.get(clusterKey, PersistentDataType.BYTE);
        if (stored != null) {
            return stored != 0;
        }

        Byte legacy = container.get(legacyKey, PersistentDataType.BYTE);
        if (legacy != null) {
            container.set(clusterKey, PersistentDataType.BYTE, legacy);
            return legacy != 0;
        }
        return true;
    }

    private Sound resolveSound(String configured, String fallback) {
        Sound resolved = parseSound(configured);
        if (resolved != null) {
            return resolved;
        }
        resolved = parseSound(fallback);
        return resolved == null ? Sound.UI_BUTTON_CLICK : resolved;
    }

    private Sound parseSound(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        String normalized = name.trim()
                .toUpperCase(Locale.ROOT)
                .replace('.', '_')
                .replace('-', '_');
        try {
            return Sound.valueOf(normalized);
        } catch (IllegalArgumentException exception) {
            plugin.getLogger().warning(
                    "Unknown sound '" + name + "'. A default sound will be used."
            );
            return null;
        }
    }

    private float clamp(float value, float minimum, float maximum) {
        if (!Float.isFinite(value)) {
            return minimum;
        }
        return Math.max(minimum, Math.min(maximum, value));
    }
}
