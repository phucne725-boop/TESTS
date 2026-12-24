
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
import java.util.Set;

/** Loads role labels, precedence and configurable Home/AH/Order quotas from roles.yml. */
public final class RoleConfigLoader implements PSCore.FeatureModule {

    private static final Map<String, Integer> DEFAULT_LIMITS = Map.of(
            "homes", 3,
            "auction-listings", 20,
            "active-orders", 10
    );

    private static final Set<String> RANK_BENEFIT_ROLES = Set.of(
            "owner", "admin", "helper", "spectator", "system",
            "media", "booster", "donater"
    );

    private final Map<String, RoleDefinition> roles = new LinkedHashMap<>();
    private File file;
    private YamlConfiguration yaml;
    private PSCore plugin;

    @Override
    public void enable(PSCore plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "roles.yml");
        load();
    }

    public void reload() {
        if (plugin == null || file == null) {
            throw new IllegalStateException("RoleConfigLoader is not enabled.");
        }
        load();
    }

    private void load() {
        YamlConfiguration loaded = YamlConfiguration.loadConfiguration(file);
        boolean changed = false;

        // Preserve old Donator spelling and user values while normalizing the ID.
        if (loaded.isConfigurationSection("roles.donator")) {
            ConfigurationSection legacy = loaded.getConfigurationSection("roles.donator");
            if (legacy != null) {
                for (String key : legacy.getKeys(false)) {
                    String target = "roles.donater." + key;
                    if (!loaded.contains(target)) {
                        loaded.set(target, legacy.get(key));
                    }
                }
                loaded.set("roles.donator", null);
                changed = true;
            }
        }

        changed |= addDefaultRole(loaded, "owner", "Owner", "&6", true, 700);
        changed |= addDefaultRole(loaded, "admin", "Admin", "&c", true, 600);
        changed |= addDefaultRole(loaded, "helper", "Helper", "&a", true, 500);
        changed |= addDefaultRole(loaded, "spectator", "Spectator", "&b", false, 400);
        changed |= addDefaultRole(loaded, "system", "System", "&d", true, 300);
        changed |= addDefaultRole(loaded, "media", "Media", "&e", false, 200);
        changed |= addDefaultRole(loaded, "booster", "Booster", "&d", true, 150);
        changed |= addDefaultRole(loaded, "donater", "Donater", "&6", true, 100);
        changed |= addDefaultRole(loaded, "builder", "Builder", "&3", true, 50);

        if ("Donator".equalsIgnoreCase(loaded.getString("roles.donater.display-name", "Donater"))) {
            loaded.set("roles.donater.display-name", "Donater");
            changed = true;
        }

        changed |= addDefaultValue(loaded, "limits.default.homes", 3);
        changed |= addDefaultValue(loaded, "limits.default.auction-listings", 20);
        changed |= addDefaultValue(loaded, "limits.default.active-orders", 10);
        changed |= addDefaultValue(loaded, "limits.apply-rank-benefits-to-survival", false);

        for (String roleId : List.of(
                "owner", "admin", "helper", "spectator", "system",
                "media", "booster", "donater", "builder"
        )) {
            boolean receivesCurrentRankBenefits = RANK_BENEFIT_ROLES.contains(roleId);
            int homes = receivesCurrentRankBenefits ? 4 : 3;
            int auction = receivesCurrentRankBenefits ? 25 : 20;
            int orders = receivesCurrentRankBenefits ? 15 : 10;
            changed |= addDefaultValue(loaded, "roles." + roleId + ".limits.homes", homes);
            changed |= addDefaultValue(loaded, "roles." + roleId + ".limits.auction-listings", auction);
            changed |= addDefaultValue(loaded, "roles." + roleId + ".limits.active-orders", orders);
        }

        changed |= validateLimits(loaded);
        if (changed || !file.exists()) {
            save(loaded);
        }

        ConfigurationSection roleSection = loaded.getConfigurationSection("roles");
        if (roleSection == null || roleSection.getKeys(false).isEmpty()) {
            throw new IllegalStateException("roles.yml does not contain any role definition.");
        }

        Map<String, RoleDefinition> parsedRoles = new LinkedHashMap<>();
        for (String rawId : roleSection.getKeys(false)) {
            String id = RoleCombinationPolicy.normalize(rawId);
            String path = "roles." + rawId + ".";
            String displayName = loaded.getString(
                    path + "display-name",
                    loaded.getString(path + "name", rawId)
            );
            try {
                RoleDefinition definition = new RoleDefinition(
                        id,
                        displayName,
                        loaded.getString(path + "color", "&7"),
                        loaded.getBoolean(path + "bold", false),
                        loaded.getInt(path + "priority", 0)
                );
                if (parsedRoles.putIfAbsent(id, definition) != null) {
                    throw new IllegalArgumentException("Duplicate role id: " + id);
                }
            } catch (IllegalArgumentException exception) {
                plugin.getLogger().warning(
                        "Ignoring invalid role '" + rawId + "': " + exception.getMessage()
                );
            }
        }

        for (String required : List.of(
                "owner", "admin", "helper", "spectator", "system",
                "media", "booster", "donater", "builder"
        )) {
            if (!parsedRoles.containsKey(required)) {
                throw new IllegalStateException(
                        "Required PS-SMP role is missing or invalid: " + required
                );
            }
        }

        this.yaml = loaded;
        this.roles.clear();
        this.roles.putAll(parsedRoles);
        plugin.getLogger().info("Loaded " + roles.size() + " role definition(s) and Home/AH/Order limits.");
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
        // Keep the project's existing fixed staff precedence intact.
        if (yaml.getInt(base + "priority", Integer.MIN_VALUE) != priority) {
            yaml.set(base + "priority", priority);
            changed = true;
        }
        return changed;
    }

    private boolean addDefaultValue(YamlConfiguration yaml, String path, Object value) {
        if (yaml.contains(path)) {
            return false;
        }
        yaml.set(path, value);
        return true;
    }

    private boolean validateLimits(YamlConfiguration loaded) {
        boolean changed = false;
        for (String key : DEFAULT_LIMITS.keySet()) {
            changed |= validateLimitPath(
                    loaded,
                    "limits.default." + key,
                    DEFAULT_LIMITS.get(key)
            );
            for (String roleId : rolesExpectedForLimitValidation()) {
                changed |= validateLimitPath(
                        loaded,
                        "roles." + roleId + ".limits." + key,
                        defaultRoleLimit(roleId, key)
                );
            }
        }
        return changed;
    }

    private int defaultRoleLimit(String roleId, String key) {
        if (!RANK_BENEFIT_ROLES.contains(roleId)) {
            return DEFAULT_LIMITS.get(key);
        }
        return switch (key) {
            case "homes" -> 4;
            case "auction-listings" -> 25;
            case "active-orders" -> 15;
            default -> DEFAULT_LIMITS.get(key);
        };
    }

    private List<String> rolesExpectedForLimitValidation() {
        return List.of(
                "owner", "admin", "helper", "spectator", "system",
                "media", "booster", "donater", "builder"
        );
    }

    private boolean validateLimitPath(YamlConfiguration loaded, String path, int fallback) {
        int value = loaded.getInt(path, fallback);
        int maximum = path.endsWith(".homes") ? 4 : Integer.MAX_VALUE;
        if (value < 0 || value > maximum) {
            plugin.getLogger().warning(
                    "Invalid quota at " + path + " (" + value + "); using " + fallback
                            + ". Supported range: 0.." + maximum + "."
            );
            loaded.set(path, fallback);
            return true;
        }
        return false;
    }

    private void save(YamlConfiguration loaded) {
        try {
            File parent = file.getParentFile();
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                throw new IOException("Could not create PSCore data folder.");
            }
            loaded.save(file);
        } catch (IOException exception) {
            throw new IllegalStateException("Could not save roles.yml.", exception);
        }
    }

    public Optional<RoleDefinition> find(String roleId) {
        if (roleId == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(roles.get(RoleCombinationPolicy.normalize(roleId)));
    }

    public List<RoleDefinition> getRoles() {
        List<RoleDefinition> result = new ArrayList<>(roles.values());
        result.sort(Comparator
                .comparingInt(RoleDefinition::priority)
                .reversed()
                .thenComparing(RoleDefinition::id));
        return List.copyOf(result);
    }

    public int getDefaultLimit(String limitKey) {
        requireKnownLimit(limitKey);
        int fallback = DEFAULT_LIMITS.get(limitKey);
        return readLimit("limits.default." + limitKey, fallback);
    }

    public int getRoleLimit(String roleId, String limitKey) {
        requireKnownLimit(limitKey);
        String normalizedRole = RoleCombinationPolicy.normalize(roleId);
        int fallback = getDefaultLimit(limitKey);
        return readLimit("roles." + normalizedRole + ".limits." + limitKey, fallback);
    }

    public boolean applyRankBenefitsToSurvival() {
        return yaml != null && yaml.getBoolean("limits.apply-rank-benefits-to-survival", false);
    }

    private int readLimit(String path, int fallback) {
        if (yaml == null) {
            return fallback;
        }
        int value = yaml.getInt(path, fallback);
        int maximum = path.endsWith(".homes") ? 4 : Integer.MAX_VALUE;
        return value < 0 || value > maximum ? fallback : value;
    }

    private void requireKnownLimit(String key) {
        if (key == null || !DEFAULT_LIMITS.containsKey(key)) {
            throw new IllegalArgumentException("Unknown role limit: " + key);
        }
    }
}
