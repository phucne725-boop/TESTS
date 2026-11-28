
package vn.phuc.pscore.auth;

public final class AuthFormFieldRules {

    public static final int MAX_FIELDS = 8;
    public static final int MAX_FIELD_LENGTH = 128;
    public static final int MAX_LABEL_LENGTH = 80;
    public static final int MAX_PLACEHOLDER_LENGTH = 100;

    private AuthFormFieldRules() {
    }

    public static boolean isValidFieldId(String id) {
        return id != null
                && id.matches("[a-zA-Z][a-zA-Z0-9_-]{0,31}");
    }

    public static boolean isValidLength(
            String value,
            int maximum
    ) {
        return value != null
                && value.length() <= maximum;
    }

    public static boolean isValidSecretLength(
            char[] value,
            int maximum
    ) {
        return value != null
                && value.length <= maximum;
    }
}
