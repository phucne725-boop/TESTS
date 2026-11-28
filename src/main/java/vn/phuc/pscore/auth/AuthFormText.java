
package vn.phuc.pscore.auth;

import java.util.Objects;

public final class AuthFormText {

    private AuthFormText() {
    }

    public static String sanitize(
            String input,
            int maximumLength
    ) {
        Objects.requireNonNull(input);

        if (maximumLength < 1) {
            throw new IllegalArgumentException(
                    "Maximum length must be positive."
            );
        }

        StringBuilder result = new StringBuilder();

        for (int i = 0;
             i < input.length() && result.length() < maximumLength;
             i++) {

            char character = input.charAt(i);

            if (Character.isISOControl(character)) {
                continue;
            }

            if (character == '\u00A7') {
                continue;
            }

            result.append(character);
        }

        return result.toString().trim();
    }

    public static String safeLabel(String input) {
        return sanitize(
                Objects.requireNonNull(input),
                AuthFormFieldRules.MAX_LABEL_LENGTH
        );
    }

    public static String safePlaceholder(String input) {
        return sanitize(
                Objects.requireNonNull(input),
                AuthFormFieldRules.MAX_PLACEHOLDER_LENGTH
        );
    }
}
