package vn.phuc.pscore.staff;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import vn.phuc.pscore.role.RoleDisplayService;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.server.ServerCommandEvent;
import org.bukkit.scheduler.BukkitTask;
import vn.phuc.pscore.PSCore;

import java.util.ArrayList;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/** Persists the single designated Owner and prevents additional OP accounts. */
public final class OwnerIdentityService
        implements PSCore.FeatureModule, Listener {

    private static final AtomicReference<OwnerIdentityService> ACTIVE =
            new AtomicReference<>();

    private PSCore plugin;
    private volatile UUID ownerUuid;
    private BukkitTask enforcementTask;
    private boolean warnedMultipleOperators;

    @Override
    public void enable(PSCore plugin) {
        this.plugin = plugin;

        String configured = plugin.getConfig().getString("owner.uuid", "").trim();
        if (!configured.isEmpty()) {
            try {
                ownerUuid = UUID.fromString(configured);
            } catch (IllegalArgumentException exception) {
                plugin.getLogger().severe(
                        "Invalid owner.uuid in config.yml. Owner protection remains locked until it is corrected."
                );
            }
        }

        if (ownerUuid == null) {
            Set<OfflinePlayer> operators = Bukkit.getOperators();
            if (operators.size() == 1) {
                setOwner(operators.iterator().next().getUniqueId());
            } else if (operators.size() > 1) {
                warnMultipleOperators();
                // Do not leave several ambiguous OPs active. Console can assign
                // the intended Owner again with the first /op <player> command.
                for (OfflinePlayer operator : new ArrayList<>(operators)) {
                    operator.setOp(false);
                    plugin.getLogger().warning(
                            "Removed ambiguous OP status from "
                                    + safeName(operator) + " ("
                                    + operator.getUniqueId() + ")."
                    );
                }
            }
        }

        ACTIVE.set(this);
        Bukkit.getPluginManager().registerEvents(this, plugin);
        reconcileOperators();

        enforcementTask = Bukkit.getScheduler().runTaskTimer(
                plugin,
                this::reconcileOperators,
                20L,
                20L
        );

        plugin.getLogger().info(
                ownerUuid == null
                        ? "Owner identity is not assigned; use the server console to run /op <player> for the intended Owner."
                        : "Unique Owner identity locked: " + ownerUuid
        );
    }

    public static boolean isOwner(UUID playerUuid) {
        OwnerIdentityService service = ACTIVE.get();
        return service != null
                && playerUuid != null
                && playerUuid.equals(service.ownerUuid)
                && Bukkit.getOfflinePlayer(playerUuid).isOp();
    }

    public static UUID getOwnerUuid() {
        OwnerIdentityService service = ACTIVE.get();
        return service == null ? null : service.ownerUuid;
    }

    private void setOwner(UUID playerUuid) {
        if (playerUuid == null) {
            return;
        }
        ownerUuid = playerUuid;
        plugin.getConfig().set("owner.uuid", playerUuid.toString());
        plugin.saveConfig();
        refreshOnlineRole(playerUuid);
        plugin.getLogger().info("Saved the unique PS-SMP Owner UUID: " + playerUuid);
    }

    /** Reconciles operator status without ever selecting an arbitrary Owner. */
    private void reconcileOperators() {
        if (ownerUuid == null) {
            Set<OfflinePlayer> operators = Bukkit.getOperators();
            if (operators.size() == 1) {
                setOwner(operators.iterator().next().getUniqueId());
            } else if (operators.size() > 1) {
                warnMultipleOperators();
                for (OfflinePlayer operator : new ArrayList<>(operators)) {
                    operator.setOp(false);
                    plugin.getLogger().warning(
                            "Removed ambiguous OP status from "
                                    + safeName(operator) + " ("
                                    + operator.getUniqueId() + ")."
                    );
                }
            }
            return;
        }

        OfflinePlayer owner = Bukkit.getOfflinePlayer(ownerUuid);
        if (!owner.isOp()) {
            owner.setOp(true);
            refreshOnlineRole(ownerUuid);
            plugin.getLogger().warning(
                    "Restored OP status to the designated Owner " + ownerUuid + "."
            );
        }

        for (OfflinePlayer operator : new ArrayList<>(Bukkit.getOperators())) {
            if (ownerUuid.equals(operator.getUniqueId())) {
                continue;
            }
            operator.setOp(false);
            refreshOnlineRole(operator.getUniqueId());
            plugin.getLogger().warning(
                    "Removed unauthorized additional OP from "
                            + safeName(operator) + " (" + operator.getUniqueId() + ")."
            );
        }
    }

    private void warnMultipleOperators() {
        if (warnedMultipleOperators) {
            return;
        }
        warnedMultipleOperators = true;
        plugin.getLogger().severe(
                "Multiple OP accounts exist and owner.uuid is not set. "
                        + "PSCore will not guess who the Owner is and is removing all ambiguous OP grants. "
                        + "Use the server console to run /op <player> once for the intended Owner; "
                        + "PSCore will persist that UUID."
        );
    }

    private void refreshOnlineRole(UUID playerUuid) {
        if (plugin == null) {
            return;
        }
        Player online = Bukkit.getPlayer(playerUuid);
        RoleDisplayService roleDisplay = plugin.getFeature(RoleDisplayService.class);
        if (online != null && roleDisplay != null) {
            roleDisplay.refreshPlayer(online);
        }
    }

    private String safeName(OfflinePlayer player) {
        String name = player.getName();
        return name == null || name.isBlank() ? "unknown" : name;
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        // Demote an unauthorized operator immediately, then reconcile the full list.
        Player player = event.getPlayer();
        if (ownerUuid != null
                && player.isOp()
                && !ownerUuid.equals(player.getUniqueId())) {
            player.setOp(false);
        }
        Bukkit.getScheduler().runTask(plugin, this::reconcileOperators);
    }

    @EventHandler
    public void onPlayerCommand(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (player.isOp() && !isOwner(player.getUniqueId())) {
            player.setOp(false);
            event.setCancelled(true);
            player.sendMessage(
                    "§cTài khoản này không phải Owner duy nhất của PS-SMP nên OP đã bị gỡ."
            );
            return;
        }
        if (blocksOperatorCommand(event.getMessage())) {
            event.setCancelled(true);
            player.sendMessage(
                    "§cPS-SMP chỉ cho phép một Owner có OP. Không thể cấp OP cho người chơi khác hoặc thu hồi OP của Owner."
            );
        }
    }

    @EventHandler
    public void onServerCommand(ServerCommandEvent event) {
        if (blocksOperatorCommand(event.getCommand())) {
            event.setCancelled(true);
            event.getSender().sendMessage(
                    "§cPS-SMP chỉ cho phép một Owner có OP. Lệnh OP/DEOP này đã bị chặn."
            );
        }
    }

    private boolean blocksOperatorCommand(String rawCommand) {
        if (rawCommand == null || rawCommand.isBlank()) {
            return false;
        }

        String normalized = rawCommand.trim();
        if (normalized.startsWith("/")) {
            normalized = normalized.substring(1);
        }

        String[] parts = normalized.split("\\s+");
        if (parts.length < 2) {
            return false;
        }

        String commandName = parts[0].toLowerCase(Locale.ROOT);
        int namespaceSeparator = commandName.lastIndexOf(':');
        if (namespaceSeparator >= 0) {
            commandName = commandName.substring(namespaceSeparator + 1);
        }

        if (!commandName.equals("op") && !commandName.equals("deop")) {
            return false;
        }

        UUID targetUuid = resolveTargetUuid(parts[1]);
        if (targetUuid == null) {
            // Unknown targets are never allowed to become an operator.
            return commandName.equals("op");
        }

        if (ownerUuid == null) {
            if (commandName.equals("op") && Bukkit.getOperators().isEmpty()) {
                // The first explicit OP assignment establishes the Owner.
                setOwner(targetUuid);
                return false;
            }
            return commandName.equals("op");
        }

        return commandName.equals("op")
                ? !ownerUuid.equals(targetUuid)
                : ownerUuid.equals(targetUuid);
    }

    private UUID resolveTargetUuid(String targetName) {
        Player online = Bukkit.getPlayerExact(targetName);
        if (online != null) {
            return online.getUniqueId();
        }

        for (OfflinePlayer operator : Bukkit.getOperators()) {
            if (operator.getName() != null
                    && operator.getName().equalsIgnoreCase(targetName)) {
                return operator.getUniqueId();
            }
        }

        OfflinePlayer offline = Bukkit.getOfflinePlayer(targetName);
        return offline.getUniqueId();
    }

    @Override
    public void disable() {
        if (enforcementTask != null) {
            enforcementTask.cancel();
            enforcementTask = null;
        }
        ACTIVE.compareAndSet(this, null);
        plugin = null;
    }
        }
