
package vn.phuc.pscore.text;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.TextDisplay;
import org.bukkit.persistence.PersistentDataType;
import vn.phuc.pscore.PSCore;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Persistent Owner-managed 2D floating text using Bukkit TextDisplay entities.
 *
 * Manually managed and feature-managed entries share the same entity,
 * persistence, restore, duplicate-removal and rendering implementation.
 */
public final class TextFeatureModule
        implements PSCore.FeatureModule {

    private static final int MAX_MANUAL_TEXT_LENGTH = 256;
    private static final int MAX_MANAGED_TEXT_LENGTH = 8_192;
    private static final Pattern MANAGED_KEY =
            Pattern.compile("[a-z0-9_-]{1,64}");
    private static final String MANUAL_SECTION = "texts";
    private static final String MANAGED_SECTION = "managed-texts";
    private static final String MANAGED_ID_PREFIX = "managed:";

    private PSCore plugin;
    private File file;
    private YamlConfiguration data;
    private NamespacedKey idKey;

    @Override
    public void enable(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.file = new File(plugin.getDataFolder(), "texts.yml");
        this.idKey = new NamespacedKey(plugin, "floating_text_id");

        loadData();

        // Spawn/Auth/End worlds are initialized by earlier feature modules.
        Bukkit.getScheduler().runTask(plugin, this::restoreAll);

        plugin.getLogger().info(
                "Persistent floating text system enabled."
        );
    }

    private void loadData() {
        if (!file.exists()) {
            try {
                if (!plugin.getDataFolder().exists()
                        && !plugin.getDataFolder().mkdirs()) {
                    throw new IOException(
                            "Could not create plugin data folder."
                    );
                }
                if (!file.createNewFile()) {
                    throw new IOException("Could not create texts.yml.");
                }
            } catch (IOException exception) {
                throw new IllegalStateException(
                        "Could not create texts.yml.",
                        exception
                );
            }
        }
        data = YamlConfiguration.loadConfiguration(file);
    }

    private void restoreAll() {
        restoreSection(MANUAL_SECTION, false);
        restoreSection(MANAGED_SECTION, true);
    }

    private void restoreSection(String sectionName, boolean managed) {
        ConfigurationSection section = data.getConfigurationSection(sectionName);
        if (section == null) {
            return;
        }
        for (String key : section.getKeys(false)) {
            if (managed) {
                restoreManagedText(key);
            } else {
                restoreManualText(key);
            }
        }
    }

    private void restoreManualText(String id) {
        restoreStoredText(MANUAL_SECTION, id, id);
    }

    private void restoreManagedText(String key) {
        restoreStoredText(
                MANAGED_SECTION,
                key,
                MANAGED_ID_PREFIX + key
        );
    }

    private void restoreStoredText(
            String sectionName,
            String key,
            String entityId
    ) {
        String path = sectionName + "." + key + ".";
        String worldName = data.getString(path + "world", "");
        World world = Bukkit.getWorld(worldName);
        if (world == null) {
            plugin.getLogger().warning(
                    "Floating text " + entityId
                            + " skipped because world is not loaded: "
                            + worldName
            );
            return;
        }

        Location location = readLocation(path, world);
        String content = data.getString(path + "content", "");
        restoreEntity(entityId, location, content);
    }

    private Location readLocation(String path, World world) {
        return new Location(
                world,
                data.getDouble(path + "x"),
                data.getDouble(path + "y"),
                data.getDouble(path + "z"),
                (float) data.getDouble(path + "yaw"),
                (float) data.getDouble(path + "pitch")
        );
    }

    private void restoreEntity(
            String entityId,
            Location location,
            String content
    ) {
        World world = Objects.requireNonNull(location.getWorld(), "location.world");
        loadChunk(location);

        TextDisplay display = findTagged(entityId);
        if (display == null) {
            display = world.spawn(location, TextDisplay.class);
            display.getPersistentDataContainer().set(
                    idKey,
                    PersistentDataType.STRING,
                    entityId
            );
        } else if (!display.getWorld().equals(world)
                || display.getLocation().distanceSquared(location) > 0.01) {
            display.teleport(location);
        }

        configure(display, content);
        removeDuplicateEntities(entityId, display);
    }

    private void configure(TextDisplay display, String content) {
        display.setText(
                ChatColor.translateAlternateColorCodes('&', content)
        );
        display.setBillboard(org.bukkit.entity.Display.Billboard.CENTER);
        display.setSeeThrough(true);
        display.setShadowed(true);
        display.setPersistent(true);
        display.setInvulnerable(true);
        display.setGravity(false);
        display.setLineWidth(400);
    }

    private TextDisplay findTagged(String entityId) {
        TextDisplay found = null;
        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : world.getEntities()) {
                if (!(entity instanceof TextDisplay display)) {
                    continue;
                }
                String stored = display.getPersistentDataContainer().get(
                        idKey,
                        PersistentDataType.STRING
                );
                if (!entityId.equals(stored)) {
                    continue;
                }
                if (found == null) {
                    found = display;
                } else {
                    display.remove();
                }
            }
        }
        return found;
    }

    private void removeDuplicateEntities(String entityId, TextDisplay keep) {
        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : new ArrayList<>(world.getEntities())) {
                if (entity == keep || !(entity instanceof TextDisplay display)) {
                    continue;
                }
                String stored = display.getPersistentDataContainer().get(
                        idKey,
                        PersistentDataType.STRING
                );
                if (entityId.equals(stored)) {
                    display.remove();
                }
            }
        }
    }

    /**
     * Creates or moves a feature-managed text display. This is the public API
     * used by AdminTool; it intentionally uses the same TextDisplay engine as
     * this shared TextDisplay implementation rather than creating a second hologram system.
     */
    public void upsertManagedText(
            String key,
            Location location,
            String content
    ) {
        requirePrimaryThread();
        validateManagedKey(key);
        validateManagedContent(content);
        Objects.requireNonNull(location, "location");
        if (location.getWorld() == null) {
            throw new IllegalArgumentException(
                    "Managed floating text location must have a loaded world."
            );
        }

        String path = MANAGED_SECTION + "." + key + ".";
        writeLocation(path, location);
        data.set(path + "content", content);
        save();
        restoreManagedText(key);
    }

    /** Updates only the content and preserves the managed text's saved location. */
    public boolean updateManagedTextContent(String key, String content) {
        requirePrimaryThread();
        validateManagedKey(key);
        validateManagedContent(content);

        String path = MANAGED_SECTION + "." + key;
        if (!data.isConfigurationSection(path)) {
            return false;
        }
        if (Objects.equals(data.getString(path + ".content", ""), content)) {
            return true;
        }

        data.set(path + ".content", content);
        save();
        restoreManagedText(key);
        return true;
    }

    /** Returns the saved managed text location when its world is currently loaded. */
    public Optional<Location> getManagedTextLocation(String key) {
        validateManagedKey(key);
        String path = MANAGED_SECTION + "." + key + ".";
        if (!data.isConfigurationSection(MANAGED_SECTION + "." + key)) {
            return Optional.empty();
        }
        World world = Bukkit.getWorld(data.getString(path + "world", ""));
        if (world == null) {
            return Optional.empty();
        }
        return Optional.of(readLocation(path, world));
    }

    /** Removes a feature-managed display and its saved configuration. */
    public boolean removeManagedText(String key) {
        requirePrimaryThread();
        validateManagedKey(key);
        String path = MANAGED_SECTION + "." + key;
        if (!data.isConfigurationSection(path)) {
            return false;
        }
        Location storedLocation = getManagedTextLocation(key).orElse(null);
        removeTaggedEntities(MANAGED_ID_PREFIX + key, storedLocation);
        data.set(path, null);
        save();
        return true;
    }

    private void validateManagedKey(String key) {
        if (key == null || !MANAGED_KEY.matcher(key).matches()) {
            throw new IllegalArgumentException(
                    "Managed text key must match [a-z0-9_-]{1,64}."
            );
        }
    }

    private void validateManagedContent(String content) {
        if (content == null || content.isBlank()) {
            throw new IllegalArgumentException(
                    "Managed floating text content cannot be blank."
            );
        }
        if (content.length() > MAX_MANAGED_TEXT_LENGTH) {
            throw new IllegalArgumentException(
                    "Managed floating text content exceeds "
                            + MAX_MANAGED_TEXT_LENGTH + " characters."
            );
        }
    }

    private void requirePrimaryThread() {
        if (!Bukkit.isPrimaryThread()) {
            throw new IllegalStateException(
                    "Floating text changes must run on the server primary thread."
            );
        }
    }

    /** Immutable view of a manually placed text display for the AdminTool GUI. */
    public record ManualTextEntry(
            String id,
            String content,
            String worldName,
            double x,
            double y,
            double z
    ) {
    }

    public List<ManualTextEntry> getManualTextEntries() {
        ConfigurationSection section = data.getConfigurationSection(MANUAL_SECTION);
        if (section == null) {
            return List.of();
        }
        List<ManualTextEntry> entries = new ArrayList<>();
        for (String id : section.getKeys(false)) {
            String path = MANUAL_SECTION + "." + id + ".";
            entries.add(new ManualTextEntry(
                    id,
                    data.getString(path + "content", ""),
                    data.getString(path + "world", ""),
                    data.getDouble(path + "x"),
                    data.getDouble(path + "y"),
                    data.getDouble(path + "z")
            ));
        }
        entries.sort(Comparator.comparingInt(entry -> {
            try {
                return Integer.parseInt(entry.id());
            } catch (NumberFormatException ignored) {
                return Integer.MAX_VALUE;
            }
        }));
        return List.copyOf(entries);
    }

    public String createManualText(Location location, String content) {
        requirePrimaryThread();
        Objects.requireNonNull(location, "location");
        if (location.getWorld() == null) {
            throw new IllegalArgumentException("Text location must have a loaded world.");
        }
        validateManualContent(content);
        String id = Integer.toString(nextId());
        String path = MANUAL_SECTION + "." + id + ".";
        writeLocation(path, location);
        data.set(path + "content", content);
        save();
        restoreManualText(id);
        return id;
    }

    public boolean updateManualText(String id, String content) {
        requirePrimaryThread();
        validateManualContent(content);
        String path = MANUAL_SECTION + "." + id;
        if (!data.isConfigurationSection(path)) {
            return false;
        }
        data.set(path + ".content", content);
        save();
        restoreManualText(id);
        return true;
    }

    public boolean moveManualText(String id, Location location) {
        requirePrimaryThread();
        Objects.requireNonNull(location, "location");
        if (location.getWorld() == null) {
            throw new IllegalArgumentException("Text location must have a loaded world.");
        }
        String path = MANUAL_SECTION + "." + id;
        if (!data.isConfigurationSection(path)) {
            return false;
        }
        writeLocation(path + ".", location);
        save();
        restoreManualText(id);
        return true;
    }

    public boolean deleteManualText(String id) {
        requirePrimaryThread();
        String path = MANUAL_SECTION + "." + id;
        if (!data.isConfigurationSection(path)) {
            return false;
        }
        String locationPath = path + ".";
        String worldName = data.getString(locationPath + "world", "");
        World world = Bukkit.getWorld(worldName);
        Location location = world == null ? null : readLocation(locationPath, world);
        removeTaggedEntities(id, location);
        data.set(path, null);
        save();
        return true;
    }

    private void validateManualContent(String content) {
        if (content == null || content.isBlank()) {
            throw new IllegalArgumentException("Nội dung không được để trống.");
        }
        if (content.length() > MAX_MANUAL_TEXT_LENGTH) {
            throw new IllegalArgumentException(
                    "Nội dung chữ nổi tối đa " + MAX_MANUAL_TEXT_LENGTH + " ký tự."
            );
        }
    }

    private int nextId() {
        ConfigurationSection section = data.getConfigurationSection(MANUAL_SECTION);
        int max = 0;
        if (section != null) {
            for (String key : section.getKeys(false)) {
                try {
                    max = Math.max(max, Integer.parseInt(key));
                } catch (NumberFormatException ignored) {
                    // Preserve non-numeric legacy keys without using them as IDs.
                }
            }
        }
        return max + 1;
    }

    private void writeLocation(String path, Location location) {
        data.set(path + "world", location.getWorld().getName());
        data.set(path + "x", location.getX());
        data.set(path + "y", location.getY());
        data.set(path + "z", location.getZ());
        data.set(path + "yaw", location.getYaw());
        data.set(path + "pitch", location.getPitch());
    }

    private void removeTaggedEntities(String entityId, Location knownLocation) {
        loadChunk(knownLocation);
        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : new ArrayList<>(world.getEntities())) {
                if (!(entity instanceof TextDisplay display)) {
                    continue;
                }
                String stored = display.getPersistentDataContainer().get(
                        idKey,
                        PersistentDataType.STRING
                );
                if (entityId.equals(stored)) {
                    display.remove();
                }
            }
        }
    }

    private void loadChunk(Location location) {
        if (location == null || location.getWorld() == null) {
            return;
        }
        location.getWorld().getChunkAt(
                location.getBlockX() >> 4,
                location.getBlockZ() >> 4
        ).load();
    }

    private void save() {
        try {
            data.save(file);
        } catch (IOException exception) {
            throw new IllegalStateException(
                    "Could not save texts.yml.",
                    exception
            );
        }
    }

    @Override
    public void disable() {
        plugin = null;
        data = null;
        file = null;
        idKey = null;
    }
}
