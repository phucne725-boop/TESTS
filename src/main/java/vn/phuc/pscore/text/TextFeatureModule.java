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
import java.util.Objects;

/**
 * Persistent Owner-managed 2D floating text using Bukkit TextDisplay entities.
 */
public final class TextFeatureModule
        implements PSCore.FeatureModule, CommandExecutor {

    private static final int MAX_TEXT_LENGTH = 256;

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

        /*
         * Spawn/Auth/End worlds are initialized by later modules.
         * Restore text on the next tick so all configured worlds are loaded.
         */
        Bukkit.getScheduler().runTask(
                plugin,
                this::restoreAll
        );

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
                    throw new IOException(
                            "Could not create texts.yml."
                    );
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
        ConfigurationSection section =
                data.getConfigurationSection("texts");

        if (section == null) {
            return;
        }

        for (String id : section.getKeys(false)) {
            restore(id);
        }
    }

    private void restore(String id) {
        String path = "texts." + id + ".";
        String worldName = data.getString(
                path + "world",
                ""
        );

        World world = Bukkit.getWorld(worldName);

        if (world == null) {
            plugin.getLogger().warning(
                    "Floating text " + id
                            + " skipped because world is not loaded: "
                            + worldName
            );
            return;
        }

        Location location = new Location(
                world,
                data.getDouble(path + "x"),
                data.getDouble(path + "y"),
                data.getDouble(path + "z"),
                (float) data.getDouble(path + "yaw"),
                (float) data.getDouble(path + "pitch")
        );

        String content = data.getString(
                path + "content",
                ""
        );

        TextDisplay entity = findTagged(world, id);

        if (entity == null) {
            entity = world.spawn(
                    location,
                    TextDisplay.class
            );

            entity.getPersistentDataContainer().set(
                    idKey,
                    PersistentDataType.STRING,
                    id
            );

        } else {
            entity.teleport(location);
        }

        configure(entity, content);
        removeDuplicateEntities(world, id, entity);
    }

    private TextDisplay findTagged(
            World world,
            String id
    ) {
        TextDisplay found = null;

        for (Entity entity : world.getEntities()) {
            if (!(entity instanceof TextDisplay display)) {
                continue;
            }

            String stored = display.getPersistentDataContainer().get(
                    idKey,
                    PersistentDataType.STRING
            );

            if (!id.equals(stored)) {
                continue;
            }

            if (found == null) {
                found = display;
            } else {
                display.remove();
            }
        }

        return found;
    }

    private void removeDuplicateEntities(
            World world,
            String id,
            TextDisplay keep
    ) {
        for (Entity entity : world.getEntities()) {
            if (entity == keep
                    || !(entity instanceof TextDisplay display)) {
                continue;
            }

            String stored = display.getPersistentDataContainer().get(
                    idKey,
                    PersistentDataType.STRING
            );

            if (id.equals(stored)) {
                display.remove();
            }
        }
    }

    private void configure(
            TextDisplay display,
            String content
    ) {
        display.setText(
                ChatColor.translateAlternateColorCodes('&', content)
        );

        display.setBillboard(
                org.bukkit.entity.Display.Billboard.CENTER
        );

        display.setSeeThrough(true);
        display.setShadowed(true);
        display.setPersistent(true);
        display.setInvulnerable(true);
        display.setGravity(false);
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(
                    "Lệnh này chỉ dành cho Owner trong game."
            );
            return true;
        }

        if (!roles.isOwner(player)) {
            player.sendMessage(
                    "§cChỉ Owner mới được quản lý chữ nổi."
            );
            return true;
        }

        if (args.length == 0) {
            player.sendMessage(
                    "§b/text create <nội dung> "
                            + "§7- tạo tại vị trí của bạn"
            );
            player.sendMessage(
                    "§b/text edit <id> <nội dung> "
                            + "§7- sửa chữ"
            );
            player.sendMessage(
                    "§b/text delete <id> §7- xóa chữ"
            );
            player.sendMessage(
                    "§b/text list §7- xem danh sách"
            );
            return true;
        }

        String sub = args[0].toLowerCase(
                java.util.Locale.ROOT
        );

        switch (sub) {
            case "create" -> create(
                    player,
                    join(args, 1)
            );

            case "edit" -> {
                if (args.length < 3) {
                    player.sendMessage(
                            "§eSử dụng: /text edit <id> <nội dung>"
                    );
                } else {
                    edit(
                            player,
                            args[1],
                            join(args, 2)
                    );
                }
            }

            case "delete", "remove" -> {
                if (args.length != 2) {
                    player.sendMessage(
                            "§eSử dụng: /text delete <id>"
                    );
                } else {
                    delete(
                            player,
                            args[1]
                    );
                }
            }

            case "list" -> list(player);

            default -> player.sendMessage(
                    "§eSử dụng: /text [create|edit|delete|list]"
            );
        }

        return true;
    }

    private void create(
            Player player,
            String content
    ) {
        if (!validContent(player, content)) {
            return;
        }

        int id = nextId();

        Location location = player.getLocation()
                .clone()
                .add(0.0, 2.0, 0.0);

        String path = "texts." + id + ".";

        writeLocation(path, location);
        data.set(path + "content", content);

        save();
        restore(Integer.toString(id));

        player.sendMessage(
                "§aĐã tạo chữ nổi ID §f" + id + "§a."
        );

        plugin.getSoundService().play(
                player,
                SoundCue.SUCCESS
        );
    }

    private void edit(
            Player player,
            String id,
            String content
    ) {
        if (!data.contains("texts." + id)) {
            player.sendMessage(
                    "§cKhông tìm thấy chữ nổi ID " + id + "."
            );
            return;
        }

        if (!validContent(player, content)) {
            return;
        }

        data.set(
                "texts." + id + ".content",
                content
        );

        save();
        restore(id);

        player.sendMessage(
                "§aĐã cập nhật chữ nổi ID §f" + id + "§a."
        );

        plugin.getSoundService().play(
                player,
                SoundCue.SUCCESS
        );
    }

    private void delete(
            Player player,
            String id
    ) {
        if (!data.contains("texts." + id)) {
            player.sendMessage(
                    "§cKhông tìm thấy chữ nổi ID " + id + "."
            );
            return;
        }

        removeTaggedEntities(id);
        data.set("texts." + id, null);
        save();

        player.sendMessage(
                "§aĐã xóa chữ nổi ID §f" + id + "§a."
        );

        plugin.getSoundService().play(
                player,
                SoundCue.SUCCESS
        );
    }

    private void list(Player player) {
        ConfigurationSection section =
                data.getConfigurationSection("texts");

        if (section == null || section.getKeys(false).isEmpty()) {
            player.sendMessage("§7Chưa có chữ nổi nào.");
            return;
        }

        List<String> ids = new ArrayList<>(
                section.getKeys(false)
        );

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
                    "§7#" + id
                            + " §f"
                            + data.getString(
                                    "texts." + id + ".content",
                                    ""
                            )
            );
        }
    }

    private boolean validContent(
            Player player,
            String content
    ) {
        if (content == null || content.isBlank()) {
            player.sendMessage(
                    "§cNội dung không được để trống."
            );
            return false;
        }

        if (content.length() > MAX_TEXT_LENGTH) {
            player.sendMessage(
                    "§cNội dung tối đa "
                            + MAX_TEXT_LENGTH
                            + " ký tự."
            );
            return false;
        }

        return true;
    }

    private int nextId() {
        ConfigurationSection section =
                data.getConfigurationSection("texts");

        int max = 0;

        if (section != null) {
            for (String key : section.getKeys(false)) {
                try {
                    max = Math.max(
                            max,
                            Integer.parseInt(key)
                    );
                } catch (NumberFormatException ignored) {
                    // Ignore non-numeric legacy keys.
                }
            }
        }

        return max + 1;
    }

    private void writeLocation(
            String path,
            Location location
    ) {
        data.set(
                path + "world",
                location.getWorld().getName()
        );

        data.set(path + "x", location.getX());
        data.set(path + "y", location.getY());
        data.set(path + "z", location.getZ());
        data.set(path + "yaw", location.getYaw());
        data.set(path + "pitch", location.getPitch());
    }

    private void removeTaggedEntities(String id) {
        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : world.getEntities()) {
                if (!(entity instanceof TextDisplay display)) {
                    continue;
                }

                String stored = display.getPersistentDataContainer().get(
                        idKey,
                        PersistentDataType.STRING
                );

                if (id.equals(stored)) {
                    display.remove();
                }
            }
        }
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

    private String join(
            String[] args,
            int start
    ) {
        if (args.length <= start) {
            return "";
        }

        return String.join(
                " ",
                java.util.Arrays.copyOfRange(
                        args,
                        start,
                        args.length
                )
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
