package vn.phuc.pscore.cluster;

import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerCommandSendEvent;
import vn.phuc.pscore.PSCore;

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;

/** Complements the existing Survival allowlist with the reverse ECO restriction. */
public final class ClusterCommandPolicy implements Listener {

    private static final Set<String> SURVIVAL_ONLY = Set.of(
            "back", "duel", "leavefight", "kit", "kits"
    );

    private static final Set<String> ALWAYS_HIDDEN = Set.of(
            "plugin", "plugins", "pl", "seed"
    );

    private final PSCore plugin;
    private final ClusterFeatureModule clusters;

    public ClusterCommandPolicy(PSCore plugin, ClusterFeatureModule clusters) {
        this.plugin = plugin;
        this.clusters = clusters;
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        ClusterId cluster = clusters.getCluster(player).orElse(null);
        String[] parts = parse(event.getMessage());
        if (parts.length == 0) {
            return;
        }

        String label = parts[0];
        if (ALWAYS_HIDDEN.contains(label)) {
            event.setCancelled(true);
            player.sendMessage("§cLệnh này không khả dụng trên PS-SMP.");
            return;
        }
        if (cluster == null) {
            event.setCancelled(true);
            player.sendMessage("§eBạn cần chọn cụm trước khi sử dụng lệnh.");
            return;
        }

        if (cluster == ClusterId.ECO && SURVIVAL_ONLY.contains(label)) {
            event.setCancelled(true);
            player.sendMessage("§cLệnh /" + label + " chỉ khả dụng trong cụm PS-Survival.");
            return;
        }

        /*
         * ClusterFeatureModule's legacy Survival whitelist predates /duel,
         * /leavefight and /kit. Dispatch these three registered commands here,
         * with the normal PluginCommand permission check, before its HIGHEST
         * listener sees the event. This keeps its whitelist intact for every
         * other command and avoids cancelling an unrelated security listener.
         */
        if (cluster == ClusterId.SURVIVAL
                && SURVIVAL_ONLY.contains(label)
                && !label.equals("back")) {
            event.setCancelled(true);
            PluginCommand registered = plugin.getCommand(label);
            if (registered == null) {
                player.sendMessage("§cLệnh /" + label + " hiện chưa được đăng ký.");
                return;
            }
            String[] args = Arrays.copyOfRange(parts, 1, parts.length);
            registered.execute(player, label, args);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onCommandSend(PlayerCommandSendEvent event) {
        Player player = event.getPlayer();
        ClusterId cluster = clusters.getCluster(player).orElse(null);

        event.getCommands().removeIf(command -> {
            String label = normalize(command);
            return ALWAYS_HIDDEN.contains(label)
                    || (cluster == ClusterId.ECO && SURVIVAL_ONLY.contains(label));
        });

        if (cluster == ClusterId.SURVIVAL) {
            event.getCommands().add("duel");
            event.getCommands().add("leavefight");
            event.getCommands().add("kit");
        }
    }

    private static String[] parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return new String[0];
        }
        String value = raw.trim();
        if (value.startsWith("/")) {
            value = value.substring(1);
        }
        if (value.isBlank()) {
            return new String[0];
        }
        String[] parts = value.split("\\s+");
        parts[0] = normalize(parts[0]);
        if (parts[0].equals("kits")) {
            parts[0] = "kit";
        }
        return parts;
    }

    private static String normalize(String command) {
        if (command == null) {
            return "";
        }
        String value = command.toLowerCase(Locale.ROOT).trim();
        int separator = value.lastIndexOf(':');
        if (separator >= 0 && separator + 1 < value.length()) {
            value = value.substring(separator + 1);
        }
        return value.startsWith("/") ? value.substring(1) : value;
    }
}
