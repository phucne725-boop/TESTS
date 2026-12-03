package vn.phuc.pscore.auth;

import java.util.Objects;

public record FloodgateFormSubmissionResult(
        boolean submitted,
        boolean cancelled,
        String message
) {
    public FloodgateFormSubmissionResult {
        Objects.requireNonNull(message);

        if (submitted && cancelled) {
            throw new IllegalArgumentException(
                    "A result cannot be submitted and cancelled."
            );
        }
    }

    public static FloodgateFormSubmissionResult success() {
        return new FloodgateFormSubmissionResult(
                true,
                false,
                "Form submitted."
        );
    }

    public static FloodgateFormSubmissionResult cancelledResult() {
        return new FloodgateFormSubmissionResult(
                false,
                true,
                "Form cancelled."
        );
    }

    public static FloodgateFormSubmissionResult failure(String message) {
        return new FloodgateFormSubmissionResult(
                false,
                false,
                message
        );
    }
}
