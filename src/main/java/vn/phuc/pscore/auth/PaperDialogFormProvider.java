package vn.phuc.pscore.auth;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.dialog.DialogResponseView;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Consumer;

public final class PaperDialogFormProvider implements AuthFormProvider {

    private final Plugin plugin;
    private final AuthFormPlatformDetector platformDetector;
    private final PaperDialogApiProbe apiProbe;
    private final PaperDialogBuilder dialogBuilder;
    private final PaperDialogResponseExtractor responseExtractor;

    private final ConcurrentMap<UUID, PaperDialogActiveForm> activeForms =
            new ConcurrentHashMap<>();

    private volatile boolean closed;

    public PaperDialogFormProvider(
            Plugin plugin,
            AuthFormPlatformDetector platformDetector,
            PaperDialogApiProbe apiProbe,
            PaperDialogBuilder dialogBuilder,
            PaperDialogResponseExtractor responseExtractor
    ) {
        this.plugin = Objects.requireNonNull(plugin);
        this.platformDetector = Objects.requireNonNull(platformDetector);
        this.apiProbe = Objects.requireNonNull(apiProbe);
        this.dialogBuilder = Objects.requireNonNull(dialogBuilder);
        this.responseExtractor = Objects.requireNonNull(responseExtractor);
    }

    @Override
    public String getProviderId() {
        return "paper-dialog";
    }

    @Override
    public int getPriority() {
        return 100;
    }

    @Override
    public boolean isAvailable() {
        return !closed && apiProbe.isAvailable();
    }

    @Override
    public boolean supports(Player player) {
        return player != null
                && player.isOnline()
                && isAvailable()
                && platformDetector.detect(player)
                        == AuthFormPlatform.JAVA;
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

        if (!supports(player)) {
            throw new IllegalStateException(
                    "Paper Dialog is not available for this player."
            );
        }

        UUID playerId = player.getUniqueId();

        PaperDialogActiveForm active = new PaperDialogActiveForm(
                playerId,
                definition.type(),
                Instant.now()
        );

        if (activeForms.putIfAbsent(playerId, active) != null) {
            throw new IllegalStateException(
                    "Player already has an active authentication dialog."
            );
        }

        try {
            Dialog dialog = dialogBuilder.build(
                    definition,
                    (response, audience) -> {
                        if (!isCurrent(playerId, active)) {
                            return;
                        }

                        if (response == null) {
                            cancel(playerId, active, onCancel);
                            return;
                        }

                        AuthFormSubmission submission =
                                responseExtractor.extract(
                                        playerId,
                                        definition,
                                        response
                                );

                        activeForms.remove(playerId, active);

                        runOnMainThread(() -> {
                            if (!player.isOnline()) {
                                submission.close();
                                return;
                            }

                            try {
                                onSubmit.accept(submission);
                            } catch (RuntimeException exception) {
                                submission.close();
                                throw exception;
                            }
                        });
                    },
                    (response, audience) ->
                            cancel(playerId, active, onCancel)
            );

            player.showDialog(dialog);

        } catch (RuntimeException exception) {
            activeForms.remove(playerId, active);
            throw exception;
        }
    }

    @Override
    public void close(Player player) {
        if (player == null) {
            return;
        }

        activeForms.remove(player.getUniqueId());

        if (player.isOnline()) {
            player.closeDialog();
        }
    }

    public int getActiveFormCount() {
        return activeForms.size();
    }

    public void shutdown() {
        closed = true;

        for (UUID playerId : activeForms.keySet()) {
            Player player = Bukkit.getPlayer(playerId);

            if (player != null && player.isOnline()) {
                player.closeDialog();
            }
        }

        activeForms.clear();
    }

    private boolean isCurrent(
            UUID playerId,
            PaperDialogActiveForm expected
    ) {
        return !closed
                && activeForms.get(playerId) == expected;
    }

    private void cancel(
            UUID playerId,
            PaperDialogActiveForm expected,
            Runnable onCancel
    ) {
        if (!activeForms.remove(playerId, expected)) {
            return;
        }

        runOnMainThread(onCancel);
    }

    private void runOnMainThread(Runnable task) {
        if (Bukkit.isPrimaryThread()) {
            task.run();
        } else {
            Bukkit.getScheduler().runTask(plugin, task);
        }
    }
                    }
