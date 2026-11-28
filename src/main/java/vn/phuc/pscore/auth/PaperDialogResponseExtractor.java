package vn.phuc.pscore.auth;

import io.papermc.paper.dialog.DialogResponseView;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public final class PaperDialogResponseExtractor {

    public AuthFormSubmission extract(
            UUID playerId,
            AuthFormDefinition definition,
            DialogResponseView response
    ) {
        Objects.requireNonNull(playerId);
        Objects.requireNonNull(definition);
        Objects.requireNonNull(response);

        Map<String, char[]> values = new HashMap<>();

        try {
            for (AuthFormField field : definition.fields()) {
                String value = response.getText(field.id());

                if (value == null) {
                    value = "";
                }

                if (value.length() > field.maxLength()) {
                    throw new IllegalArgumentException(
                            "Input exceeds maximum length: " + field.id()
                    );
                }

                values.put(field.id(), value.toCharArray());
            }

            return new AuthFormSubmission(
                    playerId,
                    definition.type(),
                    values
            );

        } finally {
            values.values().forEach(value ->
                    java.util.Arrays.fill(value, '\0')
            );
            values.clear();
        }
    }
}
