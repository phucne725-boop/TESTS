package vn.phuc.pscore.sell;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Objects;

public final class SellPriceConfigWriter {

    /**
     * Increase this value whenever the packaged default price catalogue changes.
     * Existing server files are refreshed once for each new defaults version.
     */
    private static final int PACKAGED_DEFAULTS_VERSION = 20261220;

    public boolean createIfMissing(File file) throws IOException {
        Objects.requireNonNull(file, "file");

        if (file.exists()) {
            return false;
        }

        createParentDirectory(file);

        YamlConfiguration yaml = new YamlConfiguration();

        yaml.options().header("""
                PSCore Sell Price Configuration

                Prices are the amount paid for one item.
                Use Minecraft material names in uppercase.
                A price of 0 disables selling that item.
                Do not add currency symbols to numeric prices.

                Example:
                prices:
                  OAK_LOG: 10
                  DIAMOND: 500
                """);

        yaml.set("defaults-version", PACKAGED_DEFAULTS_VERSION);
        yaml.createSection("prices");

        try {
            yaml.save(file);
            return true;
        } catch (IOException exception) {
            throw new IOException(
                    "Could not create sell price configuration.",
                    exception
            );
        }
    }

    /**
     * Refreshes the server's copied resource only when its packaged defaults
     * version is older. After the refresh, manual edits to this file remain
     * intact until a later defaults version is released.
     *
     * Manual prices set with /price are stored in SQLite and are independently
     * protected by the price-audit history during import.
     */
    public boolean syncPackagedDefaults(File file) throws IOException {
        Objects.requireNonNull(file, "file");

        createParentDirectory(file);

        if (file.isFile()) {
            YamlConfiguration existing = new YamlConfiguration();

            try {
                existing.load(file);
            } catch (InvalidConfigurationException exception) {
                // A malformed old copy is replaced by the validated packaged resource.
            }

            if (existing.getInt("defaults-version", 0)
                    >= PACKAGED_DEFAULTS_VERSION) {
                return false;
            }
        }

        try (InputStream resource = SellPriceConfigWriter.class
                .getClassLoader()
                .getResourceAsStream("sell-prices.yml")) {

            if (resource == null) {
                throw new IOException(
                        "Packaged sell-prices.yml resource is missing from the plugin JAR."
                );
            }

            Files.copy(
                    resource,
                    file.toPath(),
                    StandardCopyOption.REPLACE_EXISTING
            );
            return true;
        }
    }

    public void validateExistingFile(File file)
            throws IOException, InvalidConfigurationException {

        Objects.requireNonNull(file, "file");

        if (!file.isFile()) {
            throw new IOException(
                    "Sell price configuration does not exist."
            );
        }

        YamlConfiguration yaml = new YamlConfiguration();
        yaml.load(file);

        if (yaml.getConfigurationSection("prices") == null) {
            throw new InvalidConfigurationException(
                    "Missing required 'prices' section."
            );
        }
    }

    private static void createParentDirectory(File file)
            throws IOException {
        File parent = file.getParentFile();

        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException(
                    "Could not create sell price directory: "
                            + parent.getAbsolutePath()
            );
        }
    }
}
