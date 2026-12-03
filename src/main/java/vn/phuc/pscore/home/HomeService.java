package vn.phuc.pscore.home;

import org.bukkit.Location;
import vn.phuc.pscore.role.RoleLimitService;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public final class HomeService {

    public static final int DEFAULT_MAX_HOMES = 3;

    private final HomeRepository repository;
    private final RoleLimitService roleLimitService;

    /**
     * Compatibility constructor for tests or integrations without role limits.
     */
    public HomeService(HomeRepository repository) {
        this(repository, null);
    }

    public HomeService(
            HomeRepository repository,
            RoleLimitService roleLimitService
    ) {
        this.repository = Objects.requireNonNull(repository);
        this.roleLimitService = roleLimitService;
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

    public int getHomeLimit(UUID playerId) {
        Objects.requireNonNull(playerId);

        return roleLimitService == null
                ? DEFAULT_MAX_HOMES
                : roleLimitService.getHomeLimit(playerId);
    }

    public HomeLocation setHome(
            UUID playerId,
            String homeKey,
            Location location
    ) {
        Objects.requireNonNull(playerId);
        Objects.requireNonNull(location);

        String key = validateKey(homeKey);
        boolean replacing = repository.find(playerId, key).isPresent();
        int maxHomes = getHomeLimit(playerId);

        if (!replacing && repository.count(playerId) >= maxHomes) {
            throw new IllegalStateException(
                    "Bạn đã đạt giới hạn "
                            + maxHomes
                            + " nhà của nhóm hiện tại."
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

    public boolean deleteHome(
            UUID playerId,
            String homeKey
    ) {
        return repository.delete(
                Objects.requireNonNull(playerId),
                validateKey(homeKey)
        );
    }

    public boolean renameHome(
            UUID playerId,
            String oldKey,
            String newKey
    ) {
        Objects.requireNonNull(playerId);

        String oldName = validateKey(oldKey);
        String newName = validateKey(newKey);

        if (oldName.equals(newName)) {
            throw new IllegalArgumentException(
                    "Tên nhà mới phải khác tên nhà hiện tại."
            );
        }

        if (repository.find(playerId, oldName).isEmpty()) {
            return false;
        }

        if (repository.find(playerId, newName).isPresent()) {
            throw new IllegalArgumentException(
                    "Bạn đã có nhà mang tên đó rồi."
            );
        }

        return repository.rename(
                playerId,
                oldName,
                newName
        );
    }

    public String validateKey(String homeKey) {
        Objects.requireNonNull(homeKey, "homeKey");

        String key = homeKey.trim().toLowerCase(Locale.ROOT);

        if (!key.matches("[a-z0-9_-]{1,32}")) {
            throw new IllegalArgumentException(
                    "Tên nhà chỉ được chứa chữ tiếng Anh, số, "
                            + "dấu gạch dưới hoặc gạch ngang "
                            + "(tối đa 32 ký tự)."
            );
        }

        return key;
    }
}
