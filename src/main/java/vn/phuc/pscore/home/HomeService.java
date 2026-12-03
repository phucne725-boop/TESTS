package vn.phuc.pscore.home;

import org.bukkit.Location;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public final class HomeService {

    public static final int MAX_HOMES = 3;

    private final HomeRepository repository;

    public HomeService(HomeRepository repository) {
        this.repository = Objects.requireNonNull(repository);
    }

    public List<HomeLocation> getHomes(UUID playerId) {
        return repository.findAll(
                Objects.requireNonNull(playerId)
        );
    }

    public Optional<HomeLocation> find(
            UUID playerId,
            String homeKey
    ) {
        return repository.find(
                Objects.requireNonNull(playerId),
                validateKey(homeKey)
        );
    }

    public HomeLocation setHome(
            UUID playerId,
            String homeKey,
            Location location
    ) {
        Objects.requireNonNull(playerId);
        Objects.requireNonNull(location);

        String key = validateKey(homeKey);

        if (repository.find(playerId, key).isEmpty()
                && repository.count(playerId) >= MAX_HOMES) {
            throw new IllegalStateException(
                    "Bạn đã đạt giới hạn " + MAX_HOMES + " nhà."
            );
        }

        HomeLocation home = HomeLocation.from(
                playerId,
                key,
                location
        );

        repository.save(home);
        return home;
    }

    public boolean deleteHome(UUID playerId, String homeKey) {
        return repository.delete(
                Objects.requireNonNull(playerId),
                validateKey(homeKey)
        );
    }

    private String validateKey(String homeKey) {
        Objects.requireNonNull(homeKey, "homeKey");

        String key = homeKey.trim().toLowerCase(
                java.util.Locale.ROOT
        );

        if (!key.matches("home[1-3]")) {
            throw new IllegalArgumentException(
                    "Home key must be home1, home2 or home3."
            );
        }

        return key;
    }
}
