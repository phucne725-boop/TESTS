package vn.phuc.pscore.text;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.persistence.PersistentDataType;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.role.RoleDisplayService;
import vn.phuc.pscore.sound.SoundCue;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Persistent Owner-managed 2D floating text using Bukkit TextDisplay entities.
 *
 * Manual /text entries and feature-managed entries share the same entity,
 * persistence, restore, duplicate-removal and rendering implementation.
 */
public final class TextFeatureModule
        implements PSCore.FeatureModule, CommandExecutor {

    private static final int MAX_MANUAL_TEXT_LENGTH = 256;
    private static final int MAX_MANAGED_TEXT_LENGTH = 8_192;
    private static final Pattern MANAGED_KEY =
            Pattern.compile("[a-z0-9_-]{1,64}");
    private static final String MANUAL_SECTION = "texts";
    private static final String MANAGED_SECTION = "managed-texts";
    private static final String MANAGED_ID_PREFIX = "managed:";

    private PSCore plugin;
    private RoleDisplayService roles;
    private File file;
    private YamlConfiguration data;
    private NamespacedKey idKey;

    @Override
    public void enable(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.roles = plugin.requireFeature(RoleDisplayService.class);
        this.file = new File(plugin.getDataFolder(), "texts.yml");
        this.idKey = new NamespacedKey(plugin, "floating_text_id");

        loadData();

        // Spawn/Auth/End worlds are initialized by earlier feature modules.
        Bukkit.getScheduler().runTask(plugin, this::restoreAll);

        PluginCommand command = plugin.getCommand("text");
        if (command == null) {
            throw new IllegalStateException(
                    "Command 'text' is missing from plugin.yml."
            );
        }
        command.setExecutor(this);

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
     * /text rather than creating a second hologram implementation.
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

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Lệnh này chỉ dành cho Owner trong game.");
            return true;
        }
        if (!roles.isOwner(player)) {
            player.sendMessage("§cChỉ Owner mới được quản lý chữ nổi.");
            return true;
        }
        if (args.length == 0) {
            sendUsage(player);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "create" -> create(player, join(args, 1));
            case "edit" -> {
                if (args.length < 3) {
                    player.sendMessage(
                            "§eSử dụng: /text edit <id> <nội dung>"
                    );
                } else {
                    edit(player, args[1], join(args, 2));
                }
            }
            case "delete", "remove" -> {
                if (args.length != 2) {
                    player.sendMessage("§eSử dụng: /text delete <id>");
                } else {
                    delete(player, args[1]);
                }
            }
            case "list" -> list(player);
            default -> sendUsage(player);
        }
        return true;
    }

    private void sendUsage(Player player) {
        player.sendMessage(
                "§b/text create <nội dung> §7- tạo tại vị trí của bạn"
        );
        player.sendMessage(
                "§b/text edit <id> <nội dung> §7- sửa chữ"
        );
        player.sendMessage("§b/text delete <id> §7- xóa chữ");
        player.sendMessage("§b/text list §7- xem danh sách");
    }

    private void create(Player player, String content) {
        if (!validManualContent(player, content)) {
            return;
        }

        int id = nextId();
        Location location = player.getLocation().clone().add(0.0, 2.0, 0.0);
        String key = Integer.toString(id);
        String path = MANUAL_SECTION + "." + key + ".";

        writeLocation(path, location);
        data.set(path + "content", content);
        save();
        restoreManualText(key);

        player.sendMessage("§aĐã tạo chữ nổi ID §f" + id + "§a.");
        plugin.getSoundService().play(player, SoundCue.SUCCESS);
    }

    private void edit(Player player, String id, String content) {
        if (!data.isConfigurationSection(MANUAL_SECTION + "." + id)) {
            player.sendMessage("§cKhông tìm thấy chữ nổi ID " + id + ".");
            return;
        }
        if (!validManualContent(player, content)) {
            return;
        }

        data.set(MANUAL_SECTION + "." + id + ".content", content);
        save();
        restoreManualText(id);

        player.sendMessage("§aĐã cập nhật chữ nổi ID §f" + id + "§a.");
        plugin.getSoundService().play(player, SoundCue.SUCCESS);
    }

    private void delete(Player player, String id) {
        String path = MANUAL_SECTION + "." + id;
        if (!data.isConfigurationSection(path)) {
            player.sendMessage("§cKhông tìm thấy chữ nổi ID " + id + ".");
            return;
        }

        String locationPath = path + ".";
        String worldName = data.getString(locationPath + "world", "");
        World world = Bukkit.getWorld(worldName);
        Location location = world == null ? null : readLocation(locationPath, world);
        removeTaggedEntities(id, location);
        data.set(path, null);
        save();

        player.sendMessage("§aĐã xóa chữ nổi ID §f" + id + "§a.");
        plugin.getSoundService().play(player, SoundCue.SUCCESS);
    }

    private void list(Player player) {
        ConfigurationSection section = data.getConfigurationSection(MANUAL_SECTION);
        if (section == null || section.getKeys(false).isEmpty()) {
            player.sendMessage("§7Chưa có chữ nổi nào.");
            return;
        }

        List<String> ids = new ArrayList<>(section.getKeys(false));
        ids.sort(Comparator.comparingInt(value -> {
            try {
                return Integer.parseInt(value);
            } catch (NumberFormatException ignored) {
                return Integer.MAX_VALUE;
            }
        }));

        player.sendMessage("§b§lDanh sách chữ nổi:");
        for (String id : ids) {
            player.sendMessage(
                    "§7#" + id + " §f"
                            + data.getString(MANUAL_SECTION + "." + id + ".content", "")
            );
        }
    }

    private boolean validManualContent(Player player, String content) {
        if (content == null || content.isBlank()) {
            player.sendMessage("§cNội dung không được để trống.");
            return false;
        }
        if (content.length() > MAX_MANUAL_TEXT_LENGTH) {
            player.sendMessage(
                    "§cNội dung tối đa " + MAX_MANUAL_TEXT_LENGTH + " ký tự."
            );
            return false;
        }
        return true;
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

    private String join(String[] args, int start) {
        if (args.length <= start) {
            return "";
        }
        return String.join(
                " ",
                java.util.Arrays.copyOfRange(args, start, args.length)
        );
    }

    @Override
    public void disable() {
        plugin = null;
        roles = null;
        data = null;
        file = null;
        idKey = null;
    }
}
