package vn.phuc.pscore.auth;

import org.bukkit.plugin.Plugin;

import java.util.Objects;

public final class PaperDialogFormProviderFactory {

    private PaperDialogFormProviderFactory() {
    }

    public static PaperDialogFormProvider create(Plugin plugin) {
        Objects.requireNonNull(plugin);

        PaperDialogInputFactory inputFactory =
                new PaperDialogInputFactory();

        PaperDialogActionFactory actionFactory =
                new PaperDialogActionFactory();

        PaperDialogBuilder dialogBuilder =
                new PaperDialogBuilder(
                        inputFactory,
                        actionFactory
                );

        return new PaperDialogFormProvider(
                plugin,
                new AuthFormPlatformDetector(),
                new PaperDialogApiProbe(),
                dialogBuilder,
                new PaperDialogResponseExtractor()
        );
    }
}
