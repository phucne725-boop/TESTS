package vn.phuc.pscore.role;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.command.PluginCommand;
import org.bukkit.scheduler.BukkitTask;
import vn.phuc.pscore.PSCore;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Applies configured role styling to chat names, tab names and name tags. */
public final class RoleDisplayService implements PSCore.FeatureModule, Listener {

    private PSCore plugin;
    private RoleService roleService;
    private RoleConfigLoader roleConfig;
    private BukkitTask expiryTask;
    private final Map<UUID, RoleDefinition> activeRoles = new HashMap<>();

    public RoleDisplayService() {
    }

    @Override
    public void enable(PSCore plugin) {
        this.plugin = plugin;
        this.roleService = plugin.requireFeature(RoleService.class);
        this.roleConfig = plugin.requireFeature(RoleConfigLoader.class);

        registerCommand("staffrole", new StaffRoleCommand(plugin, roleService, roleConfig, this));
        registerCommand("staffunrole", new StaffUnroleCommand(plugin, roleService, this));
        Bukkit.getPluginManager().registerEvents(this, plugin);
        refreshAllPlayers();

        expiryTask = Bukkit.getScheduler().runTaskTimer(
                plugin,
                this::removeExpiredRoles,
                1_200L,
                1_200L
        );
    }

    private void registerCommand(String name, org.bukkit.command.CommandExecutor executor) {
        PluginCommand command = plugin.getCommand(name);
        if (command == null) {
            throw new IllegalStateException("Command '" + name + "' is missing from plugin.yml.");
        }
        command.setExecutor(executor);
        if (executor instanceof org.bukkit.command.TabCompleter completer) {
            command.setTabCompleter(completer);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Bukkit.getScheduler().runTask(plugin, () -> refreshPlayer(event.getPlayer()));
    }

    private void removeExpiredRoles() {
        try {
            int removed = roleService.removeExpired();
            if (removed > 0) {
                refreshAllPlayers();
                plugin.getLogger().info("Removed " + removed + " expired role assignment(s).");
            }
        } catch (RuntimeException exception) {
            plugin.getLogger().warning("Could not remove expired roles: " + exception.getMessage());
        }
    }

    public void refreshPlayer(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        RoleDefinition definition = loadRole(player);
        if (definition == null) {
            activeRoles.remove(player.getUniqueId());
        } else {
            activeRoles.put(player.getUniqueId(), definition);
        }
        applyName(player, definition);
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            applyRoleToBoard(viewer.getScoreboard(), player, definition);
        }
    }

    private RoleDefinition loadRole(Player player) {
        // OP always receives the Admin display role, regardless of stored roles.
        if (player.isOp()) {
            return roleConfig.find("admin").orElse(null);
        }
        try {
            return roleService.find(player.getUniqueId())
                    .flatMap(assignment -> roleConfig.find(assignment.roleId()))
                    .orElse(null);
        } catch (RuntimeException exception) {
            plugin.getLogger().warning(
                    "Could not load role for " + player.getName() + ": " + exception.getMessage()
            );
            return null;
        }
    }

    private void applyName(Player player, RoleDefinition definition) {
        if (definition == null) {
            player.setDisplayName(player.getName());
            player.setPlayerListName(player.getName());
            return;
        }
        String decorated = "[" + formatRole(definition) + ChatColor.RESET + "] "
                + ChatColor.WHITE + player.getName();
        player.setDisplayName(decorated);
        player.setPlayerListName(decorated);
    }

    public void refreshBoard(Player viewer) {
        if (viewer == null || !viewer.isOnline()) {
            return;
        }
        Scoreboard scoreboard = viewer.getScoreboard();
        for (Team team : new ArrayList<>(scoreboard.getTeams())) {
            if (team.getName().startsWith("psr_")) {
                team.unregister();
            }
        }
        for (Player target : Bukkit.getOnlinePlayers()) {
            RoleDefinition definition = activeRoles.get(target.getUniqueId());
            if (definition != null) {
                addRoleToBoard(scoreboard, target, definition);
            }
        }
    }

    private void applyRoleToBoard(Scoreboard scoreboard, Player target, RoleDefinition definition) {
        removeRoleTeamEntries(scoreboard, target.getName());
        if (definition != null) {
            addRoleToBoard(scoreboard, target, definition);
        }
    }

    private void addRoleToBoard(Scoreboard scoreboard, Player target, RoleDefinition definition) {
        String teamName = teamName(definition.id());
        Team team = scoreboard.getTeam(teamName);
        if (team == null) {
            team = scoreboard.registerNewTeam(teamName);
        }
        team.setPrefix("[" + formatRole(definition) + ChatColor.RESET + "] ");
        team.addEntry(target.getName());
    }

    private void removeRoleTeamEntries(Scoreboard scoreboard, String playerName) {
        for (Team team : scoreboard.getTeams()) {
            if (team.getName().startsWith("psr_") && team.getEntries().contains(playerName)) {
                team.removeEntry(playerName);
            }
        }
    }

    private void refreshAllPlayers() {
        activeRoles.clear();
        for (Player player : Bukkit.getOnlinePlayers()) {
            RoleDefinition definition = loadRole(player);
            if (definition != null) {
                activeRoles.put(player.getUniqueId(), definition);
            }
            applyName(player, definition);
        }
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            refreshBoard(viewer);
        }
    }

    private String teamName(String roleId) {
        String safe = roleId.replaceAll("[^a-zA-Z0-9_]", "_");
        if (safe.length() > 12) {
            safe = safe.substring(0, 12);
        }
        return "psr_" + safe;
    }

    public String formatRole(RoleDefinition definition) {
        String color = ChatColor.translateAlternateColorCodes('&', definition.color());
        return color + (definition.bold() ? ChatColor.BOLD : "")
                + definition.displayName() + ChatColor.RESET;
    }

    public Optional<RoleDefinition> getRole(Player player) {
        if (player == null) {
            return Optional.empty();
        }
        RoleDefinition definition = activeRoles.get(player.getUniqueId());
        if (definition == null && player.isOp()) {
            definition = roleConfig.find("admin").orElse(null);
        }
        return Optional.ofNullable(definition);
    }

    public Optional<RoleDefinition> getRole(OfflinePlayer player) {
        if (player == null) {
            return Optional.empty();
        }
        if (player.isOp()) {
            return roleConfig.find("admin");
        }
        if (player.isOnline()) {
            return Optional.ofNullable(activeRoles.get(player.getUniqueId()));
        }
        return roleService.find(player.getUniqueId())
                .flatMap(assignment -> roleConfig.find(assignment.roleId()));
    }

    /** Console, OP, explicit role managers and players holding Admin may manage staff roles. */
    public boolean isAdmin(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            return true;
        }
        if (player.isOp() || player.hasPermission("pscore.role.manage")) {
            return true;
        }
        return getRole(player).map(role -> role.id().equalsIgnoreCase("admin")).orElse(false);
    }

    @Override
    public void disable() {
        if (expiryTask != null) {
            expiryTask.cancel();
            expiryTask = null;
        }
        activeRoles.clear();
    }
            }
