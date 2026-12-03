package vn.phuc.pscore.auth;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.util.Objects;
import java.util.Optional;

public final class AuthReturnLocationService {

    private final PlayerLocationRepository repository;
    private final AuthLobbyWorldManager lobbyManager;

    public AuthReturnLocationService(
            PlayerLocationRepository repository,
            AuthLobbyWorldManager lobbyManager
    ) {
        this.repository = Objects.requireNonNull(repository);
        this.lobbyManager = Objects.requireNonNull(lobbyManager);
    }

    public void remember(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }

        World world = player.getWorld();

        if (lobbyManager.isAuthLobby(world)) {
            return;
        }

        Location location = player.getLocation();

        repository.save(
                player.getUniqueId(),
                new PlayerLocationSnapshot(
                        world.getName(),
                        location.getX(),
                        location.getY(),
                        location.getZ(),
                        location.getYaw(),
                        location.getPitch()
                )
        );
    }

    public boolean restore(Player player) {
        if (player == null || !player.isOnline()) {
            return false;
        }

        Optional<PlayerLocationSnapshot> saved =
                repository.find(player.getUniqueId());

        if (saved.isPresent()) {
            Location destination = resolve(saved.get());

            if (destination != null) {
                return player.teleport(destination);
            }
        }

        World fallback = Bukkit.getWorlds()
                .stream()
                .filter(world -> !lobbyManager.isAuthLobby(world))
                .findFirst()
                .orElse(null);

        if (fallback == null) {
            return false;
        }

        return player.teleport(fallback.getSpawnLocation());
    }

    private Location resolve(PlayerLocationSnapshot snapshot) {
        if (snapshot == null
                || !Double.isFinite(snapshot.getX())
                || !Double.isFinite(snapshot.getY())
                || !Double.isFinite(snapshot.getZ())) {
            return null;
        }

        World world = Bukkit.getWorld(snapshot.getWorldName());

        if (world == null || lobbyManager.isAuthLobby(world)) {
            return null;
        }

        if (snapshot.getY() < world.getMinHeight()
                || snapshot.getY() >= world.getMaxHeight()) {
            return null;
        }

        return new Location(
                world,
                snapshot.getX(),
                snapshot.getY(),
                snapshot.getZ(),
                snapshot.getYaw(),
                snapshot.getPitch()
        );
    }
}
