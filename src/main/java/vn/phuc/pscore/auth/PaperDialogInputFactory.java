package vn.phuc.pscore.auth;

import io.papermc.paper.registry.data.dialog.input.DialogInput;
import net.kyori.adventure.text.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public final class PaperDialogInputFactory {

    public List<DialogInput> create(
            AuthFormDefinition definition
    ) {
        Objects.requireNonNull(definition);

        List<DialogInput> inputs = new ArrayList<>();

        for (AuthFormField field : definition.fields()) {
            if (!field.id().matches("[a-zA-Z0-9_-]{1,64}")) {
                throw new IllegalArgumentException(
                        "Invalid Paper Dialog input ID: " + field.id()
                );
            }

            int maximumLength = Math.min(
                    field.maxLength(),
                    128
            );

            inputs.add(
                    DialogInput.text(
                            field.id(),
                            300,
                            Component.text(field.label()),
                            true,
                            "",
                            maximumLength,
                            null
                    )
            );
        }

        return List.copyOf(inputs);
    }
}
