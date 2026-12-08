package vn.phuc.pscore.role;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;
import org.bukkit.scheduler.BukkitTask;
import vn.phuc.pscore.PSCore;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/** Applies rank labels to chat, tab and player name tags. */
public final class RoleDisplayService implements PSCore.FeatureModule, Listener {

    private static final AtomicReference<RoleDisplayService> ACTIVE = new AtomicReference<>();

    private PSCore plugin;
    private RoleService roleService;
    private RoleConfigLoader roleConfig;
    private BukkitTask expiryTask;
    private final Map<UUID, RoleDefinition> activeRoles = new HashMap<>();

    @Override
    public void enable(PSCore plugin) {
        this.plugin = plugin;
        this.roleService = plugin.requireFeature(RoleService.class);
        this.roleConfig = plugin.requireFeature(RoleConfigLoader.class);
        ACTIVE.set(this);
        if (Bukkit.getOperators().size() != 1) {
            plugin.getLogger().severe(
                    "PS-SMP requires exactly one OP/Owner. Owner-only permissions are disabled until the server has exactly one operator."
            );
        }

        registerCommand("staffrole", new StaffRoleCommand(
                plugin, roleService, roleConfig, this));
        registerCommand("staffunrole", new StaffUnroleCommand(
                plugin, roleService, this));

        Bukkit.getPluginManager().registerEvents(this, plugin);
        refreshAllPlayers();

        expiryTask = Bukkit.getScheduler().runTaskTimer(
                plugin,
                this::removeExpiredRoles,
                1_200L,
                1_200L
        );
    }

    private void registerCommand(
            String name,
            org.bukkit.command.CommandExecutor executor
    ) {
        PluginCommand command = plugin.getCommand(name);
        if (command == null) {
            throw new IllegalStateException(
                    "Command '" + name + "' is missing from plugin.yml.");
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
                plugin.getLogger().info(
                        "Removed " + removed + " expired role assignment(s).");
            }
        } catch (RuntimeException exception) {
            plugin.getLogger().warning(
                    "Could not remove expired roles: " + exception.getMessage());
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
        // A joining player's scoreboard also needs every already-online role.
        refreshBoard(player);
    }

    private RoleDefinition loadRole(Player player) {
        // OP is the Owner rank; Owner is not assignable through /staffrole.
        if (player.isOp()) {
            return isSoleOwner(player.getUniqueId())
                    ? roleConfig.find("owner").orElse(null)
                    : null;
        }
        try {
            return roleService.find(player.getUniqueId())
                    .flatMap(assignment -> roleConfig.find(assignment.roleId()))
                    .orElse(null);
        } catch (RuntimeException exception) {
            plugin.getLogger().warning(
                    "Could not load role for " + player.getName() + ": "
                            + exception.getMessage());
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

        // getRoles() is sorted Owner -> Admin -> Helper -> Spectator -> System -> Media -> Donator.
        for (Player target : Bukkit.getOnlinePlayers()) {
            RoleDefinition definition = activeRoles.get(target.getUniqueId());
            if (definition != null) {
                addRoleToBoard(scoreboard, target, definition);
            }
        }
    }

    private void applyRoleToBoard(
            Scoreboard scoreboard,
            Player target,
            RoleDefinition definition
    ) {
        removeRoleTeamEntries(scoreboard, target.getName());
        if (definition != null) {
            addRoleToBoard(scoreboard, target, definition);
        }
    }

    private void addRoleToBoard(
            Scoreboard scoreboard,
            Player target,
            RoleDefinition definition
    ) {
        String teamName = teamName(definition);
        Team team = scoreboard.getTeam(teamName);
        if (team == null) {
            team = scoreboard.registerNewTeam(teamName);
        }
        team.setPrefix("[" + formatRole(definition) + ChatColor.RESET + "] ");
        team.addEntry(target.getName());
    }

    private void removeRoleTeamEntries(Scoreboard scoreboard, String playerName) {
        for (Team team : scoreboard.getTeams()) {
            if (team.getName().startsWith("psr_")
                    && team.getEntries().contains(playerName)) {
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

    private String teamName(RoleDefinition definition) {
        List<RoleDefinition> ordered = roleConfig.getRoles();
        int index = 1;
        for (int i = 0; i < ordered.size(); i++) {
            if (ordered.get(i).id().equals(definition.id())) {
                index = i + 1;
                break;
            }
        }
        String safeId = definition.id().replaceAll("[^a-zA-Z0-9_]", "_");
        if (safeId.length() > 8) {
            safeId = safeId.substring(0, 8);
        }
        return String.format(Locale.ROOT, "psr_%02d_%s", index, safeId);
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
        if (player.isOp()) {
            return isOwner(player) ? roleConfig.find("owner") : Optional.empty();
        }

        RoleDefinition previous = activeRoles.get(player.getUniqueId());
        RoleDefinition current = roleService.find(player.getUniqueId())
                .flatMap(assignment -> roleConfig.find(assignment.roleId()))
                .orElse(null);

        if (current == null) {
            activeRoles.remove(player.getUniqueId());
            if (previous != null && plugin != null && player.isOnline()) {
                Bukkit.getScheduler().runTask(plugin, () -> refreshPlayer(player));
            }
        } else {
            activeRoles.put(player.getUniqueId(), current);
        }
        return Optional.ofNullable(current);
    }

    public Optional<RoleDefinition> getRole(OfflinePlayer player) {
        if (player == null) {
            return Optional.empty();
        }
        if (player.isOp()) {
            return isSoleOwner(player.getUniqueId())
                    ? roleConfig.find("owner")
                    : Optional.empty();
        }
        if (player.isOnline()) {
            return getRole(player.getPlayer());
        }
        return roleService.find(player.getUniqueId())
                .flatMap(assignment -> roleConfig.find(assignment.roleId()));
    }

    /** Only the single operator on the server is the Owner. Multiple OPs fail closed. */
    public boolean isOwner(CommandSender sender) {
        return sender instanceof Player player && isSoleOwner(player.getUniqueId());
    }

    public static boolean isSoleOwner(UUID playerId) {
        if (playerId == null) {
            return false;
        }
        Set<org.bukkit.OfflinePlayer> operators = Bukkit.getOperators();
        if (operators.size() != 1) {
            return false;
        }
        return operators.iterator().next().getUniqueId().equals(playerId);
    }

    /** Owner and Admin have general administrative access. Console is trusted. */
    public boolean isAdmin(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            return true;
        }
        return isOwner(player) || getRole(player)
                .map(role -> role.id().equalsIgnoreCase("admin"))
                .orElse(false);
    }

    /** Owner, Admin and Helper may operate role assignment commands. */
    public boolean canManageRoles(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            return true;
        }
        return isOwner(player) || getRole(player)
                .map(role -> role.id().equalsIgnoreCase("admin")
                        || role.id().equalsIgnoreCase("helper"))
                .orElse(false);
    }

    public boolean canAssignRole(CommandSender sender, RoleDefinition definition) {
        if (definition == null || definition.id().equalsIgnoreCase("owner")) {
            return false;
        }
        if (definition.id().equalsIgnoreCase("admin")) {
            return isOwner(sender);
        }
        if (!(sender instanceof Player player)) {
            return true;
        }
        if (isOwner(player)) {
            return true;
        }
        if (!canManageRoles(player)) {
            return false;
        }
        RoleDefinition actorRole = getRole(player).orElse(null);
        // Admin/Helper may only assign roles below their own rank priority.
        return actorRole != null && actorRole.priority() > definition.priority();
    }

    public boolean canRevokeRole(CommandSender sender, String roleId) {
        if (roleId == null) {
            return false;
        }
        if (roleId.equalsIgnoreCase("owner")) {
            return false;
        }
        if (roleId.equalsIgnoreCase("admin")) {
            return isOwner(sender);
        }
        if (!(sender instanceof Player player)) {
            return true;
        }
        if (isOwner(player)) {
            return true;
        }
        if (!canManageRoles(player)) {
            return false;
        }
        RoleDefinition actorRole = getRole(player).orElse(null);
        RoleDefinition targetRole = roleConfig.find(roleId).orElse(null);
        return actorRole != null && targetRole != null
                && actorRole.priority() > targetRole.priority();
    }

    public boolean canEditPrices(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            return true;
        }
        if (player.hasPermission("pscore.sell.price") || isOwner(player)) {
            return true;
        }
        return getRole(player)
                .map(role -> role.id().equalsIgnoreCase("admin")
                        || role.id().equalsIgnoreCase("system"))
                .orElse(false);
    }

    /** Static bridge for the early-registered /price command. */
    public static boolean canEditPricesFor(CommandSender sender) {
        if (!(sender instanceof Player)) {
            return true;
        }
        RoleDisplayService service = ACTIVE.get();
        return service != null && service.canEditPrices(sender);
    }

    public boolean hasAnyRole(Player player) {
        return getRole(player).isPresent();
    }

    @Override
    public void disable() {
        if (expiryTask != null) {
            expiryTask.cancel();
            expiryTask = null;
        }
        activeRoles.clear();
        ACTIVE.compareAndSet(this, null);
    }
        }
