
package vn.phuc.pscore.sell;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.logging.Logger;

public final class SellPriceBootstrapService {

    private static final Logger LOGGER = Logger.getLogger("PSCore");

    private final SellPriceConfigWriter configWriter;
    private final SellPriceConfigLoader configLoader;
    private final SellPriceImporter importer;

    public SellPriceBootstrapService(
            SellPriceConfigWriter configWriter,
            SellPriceConfigLoader configLoader,
            SellPriceImporter importer
    ) {
        this.configWriter = Objects.requireNonNull(configWriter);
        this.configLoader = Objects.requireNonNull(configLoader);
        this.importer = Objects.requireNonNull(importer);
    }

    public SellPriceBootstrapReport initialize(File configFile) {
        Objects.requireNonNull(configFile, "configFile");

        try {
            configWriter.syncPackagedDefaults(configFile);
        } catch (Exception exception) {
            return new SellPriceBootstrapReport(
                    false,
                    0,
                    0,
                    0,
                    0,
                    1,
                    List.of(new SellPriceConfigIssue(
                            configFile.getName(),
                            "Could not create configuration: "
                                    + exception.getMessage()
                    ))
            );
        }

        SellPriceConfigLoadResult loaded =
                configLoader.load(configFile);

        if (!loaded.loaded()) {
            return new SellPriceBootstrapReport(
                    false,
                    0,
                    0,
                    0,
                    0,
                    1,
                    loaded.issues()
            );
        }

        for (SellPriceConfigIssue issue : loaded.issues()) {
            LOGGER.warning(
                    "Skipped invalid sell price entry '" + issue.key()
                            + "': " + issue.reason()
            );
        }

        List<SellPriceImporter.PriceInput> inputs =
                loaded.document().entries().stream()
                        .map(entry ->
                                new SellPriceImporter.PriceInput(
                                        entry.material(),
                                        entry.price()
                                ))
                        .toList();

        SellPriceImporter.ImportReport imported;

        try {
            imported = importer.importPrices(
                    inputs,
                    SellPriceImportMode.UPDATE_DEFAULTS,
                    null,
                    "PSCore"
            );
        } catch (RuntimeException exception) {
            List<SellPriceConfigIssue> issues =
                    new ArrayList<>(loaded.issues());

            issues.add(new SellPriceConfigIssue(
                    "prices",
                    "Could not import configured prices: "
                            + exception.getMessage()
            ));

            return new SellPriceBootstrapReport(
                    true,
                    inputs.size(),
                    0,
                    0,
                    0,
                    Math.max(1, inputs.size()),
                    issues
            );
        }

        return new SellPriceBootstrapReport(
                true,
                inputs.size(),
                imported.inserted(),
                imported.updated(),
                imported.skipped(),
                imported.failed(),
                loaded.issues()
        );
    }
}
