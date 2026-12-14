package vn.phuc.pscore.sound;

import org.bukkit.Sound;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;
import vn.phuc.pscore.PSCore;

import java.util.Locale;
import java.util.Objects;

public final class SoundService {

    private final PSCore plugin;
    private final NamespacedKey playerEnabledKey;
    private final NamespacedKey orderNotificationsKey;

    public SoundService(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin);
        this.playerEnabledKey = new NamespacedKey(
                plugin,
                "sounds-enabled"
        );
        this.orderNotificationsKey = new NamespacedKey(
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

        Sound sound = resolveSound(
                configuredSound,
                cue.getDefaultSound()
        );

        float globalVolume = (float) plugin.getConfig().getDouble(
                "sounds.volume",
                0.8
        );

        float volume = clamp(
                globalVolume,
                0.0f,
                4.0f
        );

        float pitch = clamp(
                cue.getDefaultPitch(),
                0.5f,
                2.0f
        );

        if (volume <= 0.0f) {
            return;
        }

        player.playSound(
                player.getLocation(),
                sound,
                volume,
                pitch
        );
    }

    public boolean isEnabled(Player player) {
        Objects.requireNonNull(player);

        return plugin.getConfig().getBoolean("sounds.enabled", true)
                && isPlayerEnabled(player);
    }

    /**
     * Returns the player's personal preference, independent of the
     * server-wide sounds.enabled switch.
     */
    public boolean isPlayerEnabled(Player player) {
        Objects.requireNonNull(player);

        Byte storedValue = player.getPersistentDataContainer().get(
                playerEnabledKey,
                PersistentDataType.BYTE
        );

        return storedValue == null || storedValue != 0;
    }

    /**
     * Saves the player's personal sound preference.
     * Data is stored in the player's PersistentDataContainer.
     */
    public void setPlayerEnabled(
            Player player,
            boolean enabled
    ) {
        Objects.requireNonNull(player);

        player.getPersistentDataContainer().set(
                playerEnabledKey,
                PersistentDataType.BYTE,
                (byte) (enabled ? 1 : 0)
        );
    }

    /**
     * Order delivery messages/sounds are independent from the global
     * sound toggle.
     */
    public boolean isOrderNotificationsEnabled(Player player) {
        Objects.requireNonNull(player);

        Byte stored = player.getPersistentDataContainer().get(
                orderNotificationsKey,
                PersistentDataType.BYTE
        );

        return stored == null || stored != 0;
    }

    public boolean toggleOrderNotifications(Player player) {
        boolean enabled = !isOrderNotificationsEnabled(player);

        player.getPersistentDataContainer().set(
                orderNotificationsKey,
                PersistentDataType.BYTE,
                (byte) (enabled ? 1 : 0)
        );

        return enabled;
    }

    private Sound resolveSound(
            String configured,
            String fallback
    ) {
        Sound resolved = parseSound(configured);

        if (resolved != null) {
            return resolved;
        }

        resolved = parseSound(fallback);

        if (resolved != null) {
            return resolved;
        }

        return Sound.UI_BUTTON_CLICK;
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
                    "Unknown sound '" + name
                            + "'. A default sound will be used."
            );
            return null;
        }
    }

    private float clamp(
            float value,
            float minimum,
            float maximum
    ) {
        if (!Float.isFinite(value)) {
            return minimum;
        }

        return Math.max(
                minimum,
                Math.min(maximum, value)
        );
    }
}
