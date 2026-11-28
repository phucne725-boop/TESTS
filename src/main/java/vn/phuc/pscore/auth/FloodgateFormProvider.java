
package vn.phuc.pscore.auth;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.ReflectiveOperationException;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

public final class FloodgateFormProvider
        implements AuthFormProvider {

    private static final String CUSTOM_FORM_CLASS =
            "org.geysermc.cumulus.form.CustomForm";

    private final Plugin plugin;
    private final FloodgateApiBridge floodgate;
    private final ClassLoader classLoader;
    private final FloodgateFormProviderState state;
    private final CumulusFormResponseExtractor extractor;
    private final AuthFormSubmissionFactory submissionFactory;

    public FloodgateFormProvider(Plugin plugin) {
        this.plugin = Objects.requireNonNull(plugin);

        this.floodgate = FloodgateApiBridge.create()
                .orElseThrow(() -> new IllegalStateException(
                        "Floodgate API is unavailable."
                ));

        Plugin floodgatePlugin =
                Bukkit.getPluginManager().getPlugin("floodgate");

        if (floodgatePlugin == null) {
            throw new IllegalStateException(
                    "Floodgate plugin is not installed."
            );
        }

        this.classLoader =
                floodgatePlugin.getClass().getClassLoader();

        this.state = new FloodgateFormProviderState();
        this.extractor = new CumulusFormResponseExtractor();
        this.submissionFactory = new AuthFormSubmissionFactory();
    }

    @Override
    public String getProviderId() {
        return "floodgate-cumulus";
    }

    @Override
    public int getPriority() {
        return 100;
    }

    @Override
    public boolean supports(Player player) {
        return player != null
                && player.isOnline()
                && floodgate.isFloodgatePlayer(
                        player.getUniqueId()
                );
    }

    @Override
    public boolean isAvailable() {
        try {
            Class.forName(
                    CUSTOM_FORM_CLASS,
                    false,
                    classLoader
            );

            return true;
        } catch (ClassNotFoundException | LinkageError exception) {
            return false;
        }
    }

    @Override
    public void open(
            Player player,
            AuthFormDefinition definition,
            Consumer<AuthFormSubmission> onSubmit,
            Runnable onCancel
    ) {
        Objects.requireNonNull(player);
        Objects.requireNonNull(definition);
        Objects.requireNonNull(onSubmit);
        Objects.requireNonNull(onCancel);

        if (!supports(player) || !isAvailable()) {
            throw new IllegalStateException(
                    "Floodgate form provider is unavailable."
            );
        }

        UUID playerId = player.getUniqueId();

        if (!state.markOpen(playerId)) {
            throw new IllegalStateException(
                    "A form is already open for this player."
            );
        }

        try {
            Class<?> formType = Class.forName(
                    CUSTOM_FORM_CLASS,
                    true,
                    classLoader
            );

            Object builder = CumulusReflection.invokeStatic(
                    formType,
                    "builder"
            );

            CumulusReflection.invoke(
                    builder,
                    "title",
                    definition.title()
            );

            if (!definition.description().isBlank()) {
                CumulusReflection.invoke(
                        builder,
                        "label",
                        definition.description()
                );
            }

            for (AuthFormField field : definition.fields()) {
                CumulusReflection.invoke(
                        builder,
                        "input",
                        field.label(),
                        field.placeholder(),
                        ""
                );
            }

            Consumer<Object> validHandler = response ->
                    handleValidResponse(
                            playerId,
                            definition,
                            response,
                            onSubmit
                    );

            Runnable closedHandler = () ->
                    runOnMain(() -> {
                        state.markClosed(playerId);
                        onCancel.run();
                    });

            CumulusReflection.invoke(
                    builder,
                    "validResultHandler",
                    validHandler
            );

            CumulusReflection.invoke(
                    builder,
                    "closedOrInvalidResultHandler",
                    closedHandler
            );

            Object form = CumulusReflection.invoke(
                    builder,
                    "build"
            );

            if (!floodgate.sendForm(playerId, form)) {
                throw new IllegalStateException(
                        "Floodgate rejected the form."
                );
            }

        } catch (ReflectiveOperationException | RuntimeException exception) {
            state.markClosed(playerId);

            throw new IllegalStateException(
                    "Could not open Floodgate authentication form.",
                    exception
            );
        }
    }

    private void handleValidResponse(
            UUID playerId,
            AuthFormDefinition definition,
            Object response,
            Consumer<AuthFormSubmission> onSubmit
    ) {
        runOnMain(() -> {
            try {
                Player player = Bukkit.getPlayer(playerId);

                if (player == null || !player.isOnline()) {
                    return;
                }

                List<String> values = extractor.extract(
                        response,
                        definition.fields().size()
                );

                AuthFormSubmission submission =
                        submissionFactory.create(
                                playerId,
                                definition,
                                values
                        );

                state.markClosed(playerId);
                onSubmit.accept(submission);

            } catch (Exception exception) {
                state.markClosed(playerId);

                plugin.getLogger().warning(
                        "Could not process Bedrock auth form: "
                                + exception.getMessage()
                );
            }
        });
    }

    private void runOnMain(Runnable task) {
        if (Bukkit.isPrimaryThread()) {
            task.run();
        } else {
            Bukkit.getScheduler().runTask(plugin, task);
        }
    }

    @Override
    public void close(Player player) {
        if (player != null) {
            state.markClosed(player.getUniqueId());
        }
    }

    public void shutdown() {
        state.clear();
    }
}
