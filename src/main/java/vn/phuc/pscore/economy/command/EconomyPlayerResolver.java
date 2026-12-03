package vn.phuc.pscore.economy.command;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.Optional;

public final class EconomyPlayerResolver {

    private EconomyPlayerResolver() {
    }

    public static Optional<Player> findOnline(String name) {
        if (name == null || name.isBlank()) {
            return Optional.empty();
        }

        return Bukkit.getOnlinePlayers()
                .stream()
                .filter(player -> player.getName()
                        .equalsIgnoreCase(name))
                .map(player -> (Player) player)
                .findFirst();
    }
}
