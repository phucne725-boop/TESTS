
package vn.phuc.pscore.auth;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class AuthFormSubmissionFactory {

    public AuthFormSubmission create(
            UUID playerId,
            AuthFormDefinition definition,
            List<String> values
    ) {
        if (playerId == null
                || definition == null
                || values == null
                || values.size() != definition.fields().size()) {
            throw new IllegalArgumentException(
                    "Form submission does not match its definition."
            );
        }

        Map<String, char[]> secrets = new HashMap<>();

        try {
            for (int i = 0; i < values.size(); i++) {
                AuthFormField field = definition.fields().get(i);
                String value = values.get(i);

                if (value == null
                        || value.length() > field.maxLength()
                        || (field.required() && value.isBlank())) {
                    throw new IllegalArgumentException(
                            "Invalid form field: " + field.id()
                    );
                }

                secrets.put(
                        field.id(),
                        value.toCharArray()
                );
            }

            return new AuthFormSubmission(
                    playerId,
                    definition.type(),
                    secrets
            );

        } finally {
            secrets.values().forEach(secret ->
                    Arrays.fill(secret, '\0')
            );
        }
    }
}
