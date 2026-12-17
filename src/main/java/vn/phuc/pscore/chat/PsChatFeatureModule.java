package vn.phuc.pscore.chat;

import io.papermc.paper.event.player.AsyncChatEvent;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.role.RoleDisplayService;
import vn.phuc.pscore.sound.SoundCue;
import vn.phuc.pscore.staff.OwnerIdentityService;

import java.util.Objects;

/**
 * Server-wide broadcast command with a ten-second normal-chat lock.
 * Commands and private messages are not intercepted by this listener.
 */
public final class PsChatFeatureModule
        implements PSCore.FeatureModule, Listener, CommandExecutor {

    private PSCore plugin;
    private RoleDisplayService roles;

    private volatile long normalChatBlockedUntil;

    @Override
    public void enable(PSCore plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.roles = plugin.requireFeature(RoleDisplayService.class);

        PluginCommand command = plugin.getCommand("pschat");

        if (command == null) {
            throw new IllegalStateException(
                    "Command 'pschat' is missing from plugin.yml."
            );
        }

        command.setExecutor(this);

        Bukkit.getPluginManager().registerEvents(
                this,
                plugin
        );

        plugin.getLogger().info(
                "PSChat broadcast and chat cooldown enabled."
        );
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
                    "Lệnh này chỉ dành cho người chơi Owner/Admin."
            );
            return true;
        }

        if (!roles.isAdmin(player)
                && !player.hasPermission("pscore.staff.announce")) {
            player.sendMessage(
                    "§cBạn không có quyền sử dụng /pschat."
            );
            return true;
        }

        if (args.length == 0) {
            player.sendMessage(
                    "§eSử dụng: /pschat <nội dung>"
            );
            return true;
        }

        String message = String.join(" ", args).trim();

        if (message.isBlank() || message.length() > 256) {
            player.sendMessage(
                    "§cNội dung phải từ 1 đến 256 ký tự."
            );
            return true;
        }

        normalChatBlockedUntil =
                System.currentTimeMillis() + 10_000L;

        Bukkit.broadcastMessage(
                "§b§lPS-SMP §8» §f" + message
        );

        Bukkit.broadcastMessage(
                "§7Chat thường tạm khóa trong 10 giây."
        );

        plugin.getSoundService().play(
                player,
                SoundCue.SUCCESS
        );

        return true;
    }

    @EventHandler(
            priority = EventPriority.HIGHEST,
            ignoreCancelled = true
    )
    public void onChat(AsyncChatEvent event) {
        if (System.currentTimeMillis() >= normalChatBlockedUntil) {
            return;
        }

        Player player = event.getPlayer();

        if (OwnerIdentityService.isOwner(
                player.getUniqueId()
        )) {
            return;
        }

        event.setCancelled(true);

        long remaining = Math.max(
                1L,
                (
                        normalChatBlockedUntil
                                - System.currentTimeMillis()
                                + 999L
                ) / 1000L
        );

        Bukkit.getScheduler().runTask(
                plugin,
                () -> player.sendMessage(
                        "§cChat thường đang tạm khóa. "
                                + "Vui lòng chờ "
                                + remaining
                                + " giây."
                )
        );
    }

    @Override
    public void disable() {
        normalChatBlockedUntil = 0L;
        roles = null;
        plugin = null;
    }
          }
