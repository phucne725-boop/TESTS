package vn.phuc.pscore.teleport;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.PluginManager;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.cluster.ClusterFeatureModule;
import vn.phuc.pscore.cluster.ClusterId;
import vn.phuc.pscore.sound.SoundCue;

public final class RtpCommand
        implements PSCore.FeatureModule, CommandExecutor {

    private PSCore plugin;
    private TeleportRequestManager requestManager;
    private RtpService rtpService;
    private RtpMenuController menuController;
    private TpAutoHudService tpAutoHudService;

    @Override
    public void enable(PSCore plugin) {
        this.plugin = plugin;

        TeleportListener teleportListener =
                plugin.requireFeature(TeleportListener.class);

        TeleportCountdownService countdownService =
                teleportListener.getCountdownService();

        requestManager = new TeleportRequestManager(
                plugin,
                countdownService
        );

        requestManager.start();

        PluginManager pluginManager = Bukkit.getPluginManager();
        pluginManager.registerEvents(requestManager, plugin);

        rtpService = new RtpService(
                plugin,
                new RtpWorldResolver(plugin),
                new RtpLocationFinder(),
                countdownService
        );

        tpAutoHudService = new TpAutoHudService(
                plugin,
                requestManager,
                countdownService
        );

        tpAutoHudService.start();

        menuController = new RtpMenuController(
                plugin,
                rtpService
        );

        pluginManager.registerEvents(
                menuController,
                plugin
        );

        registerCommand(
                "tpa",
                new TpaCommand(requestManager)
        );

        registerCommand(
                "tpahere",
                new TpahereCommand(requestManager)
        );

        registerCommand(
                "tpaccept",
                new TpAcceptCommand(requestManager)
        );

        registerCommand(
                "tpdeny",
                new TpDenyCommand(requestManager)
        );

        registerCommand(
                "tpauto",
                new TpAutoCommand(
                        requestManager,
                        plugin.getSoundService()
                )
        );

        registerCommand("rtp", this);
    }

    private void registerCommand(
            String name,
            CommandExecutor executor
    ) {
        PluginCommand command = plugin.getCommand(name);

        if (command == null) {
            throw new IllegalStateException(
                    "Command '" + name
                            + "' is missing from plugin.yml."
            );
        }

        command.setExecutor(executor);

        if (executor instanceof org.bukkit.command.TabCompleter completer) {
            command.setTabCompleter(completer);
        }
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Lệnh này chỉ dành cho người chơi.");
            return true;
        }

        ClusterFeatureModule clusters = plugin.getFeature(ClusterFeatureModule.class);
        if (clusters != null
                && clusters.getCluster(player).orElse(null) == ClusterId.SURVIVAL) {
            player.sendMessage("§cRTP đã bị tắt trong cụm Survival.");
            plugin.getSoundService().play(player, SoundCue.FAILURE);
            return true;
        }

        if (args.length != 0) {
            player.sendMessage("§eSử dụng: /rtp");

            plugin.getSoundService().play(
                    player,
                    SoundCue.FAILURE
            );

            return true;
        }

        if (menuController == null || rtpService == null) {
            player.sendMessage(
                    "§cHệ thống RTP hiện chưa sẵn sàng."
            );
            return true;
        }

        menuController.open(player);
        return true;
    }

    public TeleportRequestManager getRequestManager() {
        if (requestManager == null) {
            throw new IllegalStateException(
                    "Teleport request manager has not been enabled."
            );
        }

        return requestManager;
    }

    public RtpService getRtpService() {
        if (rtpService == null) {
            throw new IllegalStateException(
                    "RTP service has not been enabled."
            );
        }

        return rtpService;
    }

    @Override
    public void disable() {
        if (tpAutoHudService != null) {
            tpAutoHudService.shutdown();
            tpAutoHudService = null;
        }

        if (requestManager != null) {
            requestManager.shutdown();
            requestManager = null;
        }

        if (rtpService != null) {
            rtpService.shutdown();
            rtpService = null;
        }

        menuController = null;
        plugin = null;
    }
        }
