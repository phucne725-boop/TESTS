package vn.phuc.pscore.role;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import vn.phuc.pscore.PSCore;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/** Loads role labels and the fixed PS-SMP role precedence from roles.yml. */
public final class RoleConfigLoader implements PSCore.FeatureModule {

    private final Map<String, RoleDefinition> roles = new LinkedHashMap<>();
    private File file;

    @Override
    public void enable(PSCore plugin) {
        file = new File(plugin.getDataFolder(), "roles.yml");
        load(plugin);
    }

    private void load(PSCore plugin) {
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        boolean changed = false;

        // Migrate existing custom Donator settings without discarding their values.
        if (yaml.isConfigurationSection("roles.donator")) {
            ConfigurationSection legacy = yaml.getConfigurationSection("roles.donator");
            if (legacy != null) {
                for (String key : legacy.getKeys(false)) {
                    String target = "roles.donater." + key;
                    if (!yaml.contains(target)) {
                        yaml.set(target, legacy.get(key));
                    }
                }
                yaml.set("roles.donator", null);
                changed = true;
            }
        }

        changed |= addDefaultRole(yaml, "owner", "Owner", "&6", true, 700);
        changed |= addDefaultRole(yaml, "admin", "Admin", "&c", true, 600);
        changed |= addDefaultRole(yaml, "helper", "Helper", "&a", true, 500);
        changed |= addDefaultRole(yaml, "spectator", "Spectator", "&b", false, 400);
        changed |= addDefaultRole(yaml, "system", "System", "&d", true, 300);
        changed |= addDefaultRole(yaml, "media", "Media", "&e", false, 200);
        changed |= addDefaultRole(yaml, "booster", "Booster", "&d", true, 150);
        changed |= addDefaultRole(yaml, "donater", "Donater", "&6", true, 100);
        changed |= addDefaultRole(yaml, "builder", "Builder", "&3", true, 50);

        String donaterDisplay = yaml.getString(
                "roles.donater.display-name",
                "Donater"
        );
        if (donaterDisplay.equalsIgnoreCase("Donator")) {
            yaml.set("roles.donater.display-name", "Donater");
            changed = true;
        }

        if (changed || !file.exists()) {
            save(yaml);
        }

        ConfigurationSection section = yaml.getConfigurationSection("roles");
        if (section == null || section.getKeys(false).isEmpty()) {
            throw new IllegalStateException(
                    "roles.yml does not contain any role definition."
            );
        }

        roles.clear();
        for (String rawId : section.getKeys(false)) {
            String id = rawId.toLowerCase(Locale.ROOT);
            String path = "roles." + rawId + ".";
            String displayName = yaml.getString(
                    path + "display-name",
                    yaml.getString(path + "name", rawId)
            );

            try {
                RoleDefinition definition = new RoleDefinition(
                        id,
                        displayName,
                        yaml.getString(path + "color", "&7"),
                        yaml.getBoolean(path + "bold", false),
                        yaml.getInt(path + "priority", 0)
                );
                if (roles.putIfAbsent(id, definition) != null) {
                    throw new IllegalArgumentException(
                            "Duplicate role id: " + id
                    );
                }
            } catch (IllegalArgumentException exception) {
                plugin.getLogger().warning(
                        "Ignoring invalid role '" + rawId + "': "
                                + exception.getMessage()
                );
            }
        }

        for (String required : List.of(
                "owner",
                "admin",
                "helper",
                "spectator",
                "system",
                "media",
                "booster",
                "donater",
                "builder"
        )) {
            if (!roles.containsKey(required)) {
                throw new IllegalStateException(
                        "Required PS-SMP role is missing or invalid: " + required
                );
            }
        }

        plugin.getLogger().info(
                "Loaded " + roles.size() + " role definition(s)."
        );
    }

    private boolean addDefaultRole(
            YamlConfiguration yaml,
            String id,
            String displayName,
            String color,
            boolean bold,
            int priority
    ) {
        String base = "roles." + id + ".";
        boolean changed = false;

        if (!yaml.contains(base + "display-name")) {
            yaml.set(base + "display-name", displayName);
            changed = true;
        }
        if (!yaml.contains(base + "color")) {
            yaml.set(base + "color", color);
            changed = true;
        }
        if (!yaml.contains(base + "bold")) {
            yaml.set(base + "bold", bold);
            changed = true;
        }
        // Keep the agreed precedence even for roles.yml generated by an older build.
        if (yaml.getInt(base + "priority", Integer.MIN_VALUE) != priority) {
            yaml.set(base + "priority", priority);
            changed = true;
        }
        return changed;
    }

    private void save(YamlConfiguration yaml) {
        try {
            File parent = file.getParentFile();
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                throw new IOException(
                        "Could not create PSCore data folder."
                );
            }
            yaml.save(file);
        } catch (IOException exception) {
            throw new IllegalStateException(
                    "Could not save roles.yml.",
                    exception
            );
        }
    }

    public Optional<RoleDefinition> find(String roleId) {
        if (roleId == null) {
            return Optional.empty();
        }
        String normalized = roleId.trim().toLowerCase(Locale.ROOT);
        if (normalized.equals("donator")) {
            normalized = "donater";
        }
        return Optional.ofNullable(roles.get(normalized));
    }

    public List<RoleDefinition> getRoles() {
        List<RoleDefinition> result = new ArrayList<>(roles.values());
        result.sort(Comparator
                .comparingInt(RoleDefinition::priority)
                .reversed()
                .thenComparing(RoleDefinition::id));
        return List.copyOf(result);
    }
}
