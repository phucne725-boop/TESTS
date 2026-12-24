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
import vn.phuc.pscore.staff.OwnerIdentityService;
import vn.phuc.pscore.staff.StaffModeAccess;
import vn.phuc.pscore.team.TeamFeatureModule;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/** Applies rank labels and centralizes role-based permissions. */
public final class RoleDisplayService
        implements PSCore.FeatureModule, Listener {

    private static final AtomicReference<RoleDisplayService> ACTIVE =
            new AtomicReference<>();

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

        if (OwnerIdentityService.getOwnerUuid() == null) {
            plugin.getLogger().severe(
                    "Owner is not assigned. Keep exactly the intended Owner as OP so PSCore can lock its UUID."
            );
        }

        registerCommand(
                "staffrole",
                new StaffRoleCommand(plugin, roleService, roleConfig, this)
        );

        registerCommand(
                "staffunrole",
                new StaffUnroleCommand(plugin, roleService, this)
        );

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
                    "Command '" + name + "' is missing from plugin.yml."
            );
        }

        command.setExecutor(executor);

        if (executor instanceof org.bukkit.command.TabCompleter completer) {
            command.setTabCompleter(completer);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Bukkit.getScheduler().runTask(
                plugin,
                () -> refreshPlayer(event.getPlayer())
        );
    }

    private void removeExpiredRoles() {
        try {
            int removed = roleService.removeExpired();

            if (removed > 0) {
                refreshAllPlayers();
                plugin.getLogger().info(
                        "Removed " + removed + " expired role assignment(s)."
                );
            }
        } catch (RuntimeException exception) {
            plugin.getLogger().warning(
                    "Could not remove expired roles: " + exception.getMessage()
            );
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

        refreshBoard(player);
    }

    private RoleDefinition loadRole(Player player) {
        if (player.isOp()) {
            return isSoleOwner(player.getUniqueId())
                    ? roleConfig.find("owner").orElse(null)
                    : null;
        }

        try {
            return roleService.find(player.getUniqueId())
                    .flatMap(assignment ->
                            roleConfig.find(assignment.roleId())
                    )
                    .orElse(null);
        } catch (RuntimeException exception) {
            plugin.getLogger().warning(
                    "Could not load role for " + player.getName()
                            + ": " + exception.getMessage()
            );
            return null;
        }
    }

    private void applyName(
            Player player,
            RoleDefinition definition
    ) {
        String teamTag = TeamFeatureModule.getDisplayTag(player.getUniqueId());
        if (definition == null) {
            String decorated = teamTag.isBlank()
                    ? player.getName()
                    : teamTag + " " + ChatColor.WHITE + player.getName();
            player.setDisplayName(decorated);
            player.setPlayerListName(decorated);
            return;
        }

        String roleTag = formatRoleTags(player.getUniqueId(), definition);
        String decorated = roleTag
                + (teamTag.isBlank() ? " " : " " + teamTag + " ")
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
            if (team.getName().startsWith("psr_")
                    || team.getName().startsWith("psrt_")) {
                team.unregister();
            }
        }

        for (Player target : Bukkit.getOnlinePlayers()) {
            RoleDefinition definition =
                    activeRoles.get(target.getUniqueId());

            if (definition != null) {
                addRoleToBoard(scoreboard, target, definition);
            } else {
                addTeamOnlyToBoard(scoreboard, target);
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
        } else {
            addTeamOnlyToBoard(scoreboard, target);
        }
    }

    private void addTeamOnlyToBoard(Scoreboard scoreboard, Player target) {
        String teamTag = TeamFeatureModule.getDisplayTag(target.getUniqueId());
        if (teamTag.isBlank()) {
            return;
        }

        String compactId = target.getUniqueId().toString()
                .replace("-", "");
        String teamName = "psrt_" + compactId.substring(0, 10);
        Team team = scoreboard.getTeam(teamName);
        if (team == null) {
            team = scoreboard.registerNewTeam(teamName);
        }
        team.setPrefix(teamTag + " ");
        team.addEntry(target.getName());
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

        team.setPrefix(
                "[" + formatRole(definition) + ChatColor.RESET + "]"
                        + (TeamFeatureModule.getDisplayTag(target.getUniqueId()).isBlank()
                                ? " "
                                : " " + TeamFeatureModule.getDisplayTag(target.getUniqueId()) + " ")
        );
        team.addEntry(target.getName());
    }

    private void removeRoleTeamEntries(
            Scoreboard scoreboard,
            String playerName
    ) {
        for (Team team : scoreboard.getTeams()) {
            if ((team.getName().startsWith("psr_")
                    || team.getName().startsWith("psrt_"))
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

    private String formatRoleTags(UUID playerId, RoleDefinition primary) {
        List<RoleDefinition> definitions = new ArrayList<>();
        if (primary != null) {
            definitions.add(primary);
        }
        for (RoleAssignment assignment : roleService.findAll(playerId)) {
            roleConfig.find(assignment.roleId()).ifPresent(definition -> {
                if (definitions.stream().noneMatch(existing -> existing.id().equals(definition.id()))) {
                    definitions.add(definition);
                }
            });
        }
        if (definitions.isEmpty()) {
            return "";
        }
        return definitions.stream()
                .map(definition -> "[" + formatRole(definition) + ChatColor.RESET + "]")
                .collect(java.util.stream.Collectors.joining(" "));
    }

    public String formatRole(RoleDefinition definition) {
        String color = ChatColor.translateAlternateColorCodes(
                '&',
                definition.color()
        );

        return color
                + (definition.bold() ? ChatColor.BOLD : "")
                + definition.displayName()
                + ChatColor.RESET;
    }

    public Optional<RoleDefinition> getRole(Player player) {
        if (player == null) {
            return Optional.empty();
        }

        if (player.isOp()) {
            return isOwner(player)
                    ? roleConfig.find("owner")
                    : Optional.empty();
        }

        RoleDefinition previous = activeRoles.get(player.getUniqueId());

        RoleDefinition current = roleService.find(player.getUniqueId())
                .flatMap(assignment ->
                        roleConfig.find(assignment.roleId())
                )
                .orElse(null);

        if (current == null) {
            activeRoles.remove(player.getUniqueId());

            if (previous != null && plugin != null && player.isOnline()) {
                Bukkit.getScheduler().runTask(
                        plugin,
                        () -> refreshPlayer(player)
                );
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
                .flatMap(assignment ->
                        roleConfig.find(assignment.roleId())
                );
    }

    public boolean isOwner(CommandSender sender) {
        return sender instanceof Player player
                && isSoleOwner(player.getUniqueId());
    }

    public static boolean isSoleOwner(UUID playerId) {
        return OwnerIdentityService.isOwner(playerId);
    }

    /** Owner and Admin have general administrative access. Console is trusted. */
    public boolean isAdmin(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            return true;
        }

        return isOwner(player)
                || getRole(player)
                .map(role -> role.id().equalsIgnoreCase("admin"))
                .orElse(false);
    }

    /** Owner, Admin and Helper may operate role assignment commands. */
    public boolean canManageRoles(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            return true;
        }

        return isOwner(player)
                || getRole(player)
                .map(role ->
                        role.id().equalsIgnoreCase("admin")
                                || role.id().equalsIgnoreCase("helper")
                )
                .orElse(false);
    }

    public boolean canAssignRole(
            CommandSender sender,
            RoleDefinition definition
    ) {
        if (definition == null
                || definition.id().equalsIgnoreCase("owner")) {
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

        return actorRole != null
                && actorRole.priority() > definition.priority();
    }

    public boolean canRevokeRole(
            CommandSender sender,
            String roleId
    ) {
        if (roleId == null || roleId.equalsIgnoreCase("owner")) {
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

        return actorRole != null
                && targetRole != null
                && actorRole.priority() > targetRole.priority();
    }

    /** Owner, Admin and System may edit prices regardless of Staff Mode. */
    public boolean canEditPrices(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            return true;
        }

        if (isOwner(player)) {
            return true;
        }

        RoleDefinition role = getRole(player).orElse(null);
        if (role != null && role.id().equalsIgnoreCase("admin")) {
            return true;
        }
        if (role != null && role.id().equalsIgnoreCase("system")) {
            return true;
        }

        return player.hasPermission("pscore.sell.price");
    }

    public static boolean canEditPricesFor(CommandSender sender) {
        if (!(sender instanceof Player)) {
            return true;
        }

        RoleDisplayService service = ACTIVE.get();

        return service != null && service.canEditPrices(sender);
    }

    /** Owner/Admin and designated staff ranks may use staff teleport. */
    public boolean canUseStaffTeleport(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            return true;
        }

        if (isAdmin(player)
                || player.hasPermission("pscore.staff.teleport")) {
            return true;
        }

        return getRole(player)
                .map(role ->
                        role.id().equalsIgnoreCase("helper")
                                || role.id().equalsIgnoreCase("system")
                                || role.id().equalsIgnoreCase("spectator")
                )
                .orElse(false);
    }

    /** Non-Owner staff may review suspect evidence only while Owner Staff Mode is active. */
    public boolean canReviewSuspects(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            return true;
        }

        if (!isOwner(player) && !StaffModeAccess.isGlobalModeEnabled()) {
            return false;
        }

        if (isAdmin(player) || player.hasPermission("pscore.staff.sus")) {
            return true;
        }

        return getRole(player)
                .map(role ->
                        role.id().equalsIgnoreCase("helper")
                                || role.id().equalsIgnoreCase("system")
                                || role.id().equalsIgnoreCase("spectator")
                )
                .orElse(false);
    }

    /** Damage override is restricted to Admin/Owner, Helper or delegated staff. */
    public boolean canUseDamage(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            return true;
        }

        if (isAdmin(player)
                || player.hasPermission("pscore.staff.damage")) {
            return true;
        }

        return getRole(player)
                .map(role -> role.id().equalsIgnoreCase("helper"))
                .orElse(false);
    }

    /** Ban power is restricted to Admin/Owner unless explicitly delegated. */
    public boolean canBan(CommandSender sender) {
        if (!(sender instanceof Player)) {
            return true;
        }

        return isAdmin(sender)
                || sender.hasPermission("pscore.staff.ban");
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
