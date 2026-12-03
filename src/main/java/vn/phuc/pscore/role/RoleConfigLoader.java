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

/**
 * Loads configurable role labels from plugins/PSCore/roles.yml.
 */
public final class RoleConfigLoader implements PSCore.FeatureModule {

    private final Map<String, RoleDefinition> roles =
            new LinkedHashMap<>();

    private File file;

    public RoleConfigLoader() {
    }

    @Override
    public void enable(PSCore plugin) {
        file = new File(
                plugin.getDataFolder(),
                "roles.yml"
        );

        load(plugin);
    }

    private void load(PSCore plugin) {
        YamlConfiguration yaml =
                YamlConfiguration.loadConfiguration(file);

        boolean changed = addDefaultRole(
                yaml,
                "admin",
                "Admin",
                "&c",
                true,
                1000
        );

        changed |= addDefaultRole(
                yaml,
                "media",
                "Media",
                "&7",
                false,
                0
        );

        changed |= addDefaultRole(
                yaml,
                "spectator",
                "Spectator",
                "&7",
                false,
                0
        );

        changed |= addDefaultRole(
                yaml,
                "system",
                "System",
                "&7",
                false,
                0
        );

        changed |= addDefaultRole(
                yaml,
                "helper",
                "Helper",
                "&7",
                false,
                0
        );

        if (changed || !file.exists()) {
            save(yaml);
        }

        ConfigurationSection section =
                yaml.getConfigurationSection("roles");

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

            String color = yaml.getString(
                    path + "color",
                    "&7"
            );

            boolean bold = yaml.getBoolean(
                    path + "bold",
                    false
            );

            int priority = yaml.getInt(
                    path + "priority",
                    0
            );

            try {
                RoleDefinition definition = new RoleDefinition(
                        id,
                        displayName,
                        color,
                        bold,
                        priority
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

        if (roles.isEmpty()) {
            throw new IllegalStateException(
                    "roles.yml does not contain a valid role definition."
            );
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
            yaml.set(
                    base + "display-name",
                    displayName
            );
            changed = true;
        }

        if (!yaml.contains(base + "color")) {
            yaml.set(
                    base + "color",
                    color
            );
            changed = true;
        }

        if (!yaml.contains(base + "bold")) {
            yaml.set(
                    base + "bold",
                    bold
            );
            changed = true;
        }

        if (!yaml.contains(base + "priority")) {
            yaml.set(
                    base + "priority",
                    priority
            );
            changed = true;
        }

        return changed;
    }

    private void save(YamlConfiguration yaml) {
        try {
            File parent = file.getParentFile();

            if (parent != null
                    && !parent.exists()
                    && !parent.mkdirs()) {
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

        return Optional.ofNullable(
                roles.get(
                        roleId.trim().toLowerCase(Locale.ROOT)
                )
        );
    }

    public List<RoleDefinition> getRoles() {
        List<RoleDefinition> result =
                new ArrayList<>(roles.values());

        result.sort(
                Comparator.comparingInt(RoleDefinition::priority)
                        .reversed()
                        .thenComparing(RoleDefinition::id)
        );

        return List.copyOf(result);
    }
            }
