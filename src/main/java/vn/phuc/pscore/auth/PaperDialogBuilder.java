package vn.phuc.pscore.auth;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.dialog.DialogResponseView;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.BiConsumer;

public final class PaperDialogBuilder {

    private final PaperDialogInputFactory inputFactory;
    private final PaperDialogActionFactory actionFactory;

    public PaperDialogBuilder(
            PaperDialogInputFactory inputFactory,
            PaperDialogActionFactory actionFactory
    ) {
        this.inputFactory = Objects.requireNonNull(inputFactory);
        this.actionFactory = Objects.requireNonNull(actionFactory);
    }

    public Dialog build(
            AuthFormDefinition definition,
            BiConsumer<DialogResponseView, Player> onSubmit,
            BiConsumer<DialogResponseView, Player> onCancel
    ) {
        Objects.requireNonNull(definition);
        Objects.requireNonNull(onSubmit);
        Objects.requireNonNull(onCancel);

        List<DialogBody> body = new ArrayList<>();

        if (!definition.description().isBlank()) {
            body.add(
                    DialogBody.plainMessage(
                            Component.text(definition.description())
                    )
            );
        }

        DialogBase base = DialogBase.builder(
                        Component.text(definition.title())
                )
                .canCloseWithEscape(false)
                .body(body)
                .inputs(inputFactory.create(definition))
                .build();

        DialogAction submitAction = actionFactory.create(onSubmit);
        DialogAction cancelAction = actionFactory.create(onCancel);

        ActionButton submitButton = ActionButton.builder(
                        Component.text(definition.submitLabel())
                )
                .width(150)
                .action(submitAction)
                .build();

        ActionButton cancelButton = ActionButton.builder(
                        Component.text(
                                definition.cancelLabel().isBlank()
                                        ? "Hủy"
                                        : definition.cancelLabel()
                        )
                )
                .width(150)
                .action(cancelAction)
                .build();

        return Dialog.create(builder -> builder.empty()
                .base(base)
                .type(
                        DialogType.confirmation(
                                submitButton,
                                cancelButton
                        )
                )
        );
    }
    }
