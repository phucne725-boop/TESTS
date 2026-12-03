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

/** Loads configurable role labels from plugins/PSCore/roles.yml. */
public final class RoleConfigLoader implements PSCore.FeatureModule {

    private final Map<String, RoleDefinition> roles = new LinkedHashMap<>();
    private File file;

    public RoleConfigLoader() {
    }

    @Override
    public void enable(PSCore plugin) {
        file = new File(plugin.getDataFolder(), "roles.yml");
        load(plugin);
    }

    private void load(PSCore plugin) {
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);

        if (!file.exists()) {
            yaml.set("roles.admin.display-name", "Admin");
            yaml.set("roles.admin.color", "&c");
            yaml.set("roles.admin.bold", true);
            yaml.set("roles.admin.priority", 1000);
            save(yaml);
        }

        ConfigurationSection section = yaml.getConfigurationSection("roles");
        if (section == null || section.getKeys(false).isEmpty()) {
            yaml.set("roles.admin.display-name", "Admin");
            yaml.set("roles.admin.color", "&c");
            yaml.set("roles.admin.bold", true);
            yaml.set("roles.admin.priority", 1000);
            save(yaml);
            section = yaml.getConfigurationSection("roles");
        }

        roles.clear();
        for (String rawId : section.getKeys(false)) {
            String id = rawId.toLowerCase(Locale.ROOT);
            String path = "roles." + rawId + ".";

            String displayName = yaml.getString(
                    path + "display-name",
                    yaml.getString(path + "name", rawId)
            );
            String color = yaml.getString(path + "color", "&7");
            boolean bold = yaml.getBoolean(path + "bold", false);
            int priority = yaml.getInt(path + "priority", 0);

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

    private void save(YamlConfiguration yaml) {
        try {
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
                roles.get(roleId.trim().toLowerCase(Locale.ROOT))
        );
    }

    public List<RoleDefinition> getRoles() {
        List<RoleDefinition> result = new ArrayList<>(roles.values());
        result.sort(
                Comparator.comparingInt(RoleDefinition::priority)
                        .reversed()
                        .thenComparing(RoleDefinition::id)
        );
        return List.copyOf(result);
    }
}
