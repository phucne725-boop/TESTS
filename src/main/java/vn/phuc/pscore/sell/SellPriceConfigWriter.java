package vn.phuc.pscore.sell;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.Objects;

public final class SellPriceConfigWriter {

    public boolean createIfMissing(File file) throws IOException {
        Objects.requireNonNull(file, "file");

        if (file.exists()) {
            return false;
        }

        File parent = file.getParentFile();

        if (parent != null && !parent.exists()
                && !parent.mkdirs()) {
            throw new IOException(
                    "Could not create sell price directory: "
                            + parent.getAbsolutePath()
            );
        }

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
}
