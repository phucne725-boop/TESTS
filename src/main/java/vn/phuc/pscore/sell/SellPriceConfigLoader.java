package vn.phuc.pscore.sell;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import vn.phuc.pscore.economy.Money;

import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public final class SellPriceConfigLoader {

    public SellPriceConfigLoadResult load(File file) {
        Objects.requireNonNull(file, "file");

        if (!file.isFile()) {
            return failure(file, "Price configuration file does not exist.");
        }

        YamlConfiguration yaml = new YamlConfiguration();

        try {
            yaml.load(file);
        } catch (IOException | InvalidConfigurationException exception) {
            return failure(
                    file,
                    "Could not parse YAML: " + exception.getMessage()
            );
        }

        ConfigurationSection prices =
                yaml.getConfigurationSection("prices");

        if (prices == null) {
            return new SellPriceConfigLoadResult(
                    file,
                    new SellPriceConfigDocument(List.of()),
                    List.of(new SellPriceConfigIssue(
                            "prices",
                            "Missing prices section."
                    )),
                    true
            );
        }

        List<SellPriceConfigEntry> entries = new ArrayList<>();
        List<SellPriceConfigIssue> issues = new ArrayList<>();
        Set<Material> seen = EnumSet.noneOf(Material.class);

        for (Map.Entry<String, Object> value
                : prices.getValues(false).entrySet()) {

            String key = value.getKey()
                    .trim()
                    .toUpperCase(Locale.ROOT);

            Material material = Material.matchMaterial(key);

            if (material == null) {
                issues.add(new SellPriceConfigIssue(
                        key,
                        "Unknown Minecraft material."
                ));
                continue;
            }

            if (material.isAir() || !material.isItem()) {
                issues.add(new SellPriceConfigIssue(
                        key,
                        "Material is not a valid sellable item."
                ));
                continue;
            }

            if (!seen.add(material)) {
                issues.add(new SellPriceConfigIssue(
                        key,
                        "Duplicate material entry."
                ));
                continue;
            }

            Object rawPrice = value.getValue();

            if (!(rawPrice instanceof Number number)) {
                issues.add(new SellPriceConfigIssue(
                        key,
                        "Price must be a non-negative integer."
                ));
                continue;
            }

            try {
                long amount = new BigDecimal(number.toString())
                        .longValueExact();

                if (amount < 0) {
                    throw new ArithmeticException(
                            "Negative price."
                    );
                }

                entries.add(new SellPriceConfigEntry(
                        material,
                        Money.of(amount)
                ));
            } catch (NumberFormatException
                     | ArithmeticException exception) {
                issues.add(new SellPriceConfigIssue(
                        key,
                        "Price is invalid or exceeds the supported range."
                ));
            }
        }

        return new SellPriceConfigLoadResult(
                file,
                new SellPriceConfigDocument(entries),
                issues,
                true
        );
    }

    private SellPriceConfigLoadResult failure(
            File file,
            String reason
    ) {
        return new SellPriceConfigLoadResult(
                file,
                new SellPriceConfigDocument(List.of()),
                List.of(new SellPriceConfigIssue(
                        file.getName(),
                        reason
                )),
                false
        );
    }
                           }
