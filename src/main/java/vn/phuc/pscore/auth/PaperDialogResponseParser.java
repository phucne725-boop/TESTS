package vn.phuc.pscore.auth;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

public final class PaperDialogResponseParser {

    public PaperDialogResponseData parse(
            Map<String, ?> rawValues,
            Set<String> allowedFields
    ) {
        if (rawValues == null || allowedFields == null) {
            throw new IllegalArgumentException(
                    "Dialog response data is missing."
            );
        }

        if (!allowedFields.containsAll(rawValues.keySet())) {
            throw new IllegalArgumentException(
                    "Unexpected dialog response field."
            );
        }

        Map<String, String> parsed = new HashMap<>();

        for (Map.Entry<String, ?> entry : rawValues.entrySet()) {
            Object rawValue = entry.getValue();

            if (!(rawValue instanceof String value)) {
                throw new IllegalArgumentException(
                        "Dialog input must be text."
                );
            }

            if (value.length() > 128) {
                throw new IllegalArgumentException(
                        "Dialog input is too long."
                );
            }

            parsed.put(entry.getKey(), value);
        }

        return new PaperDialogResponseData(parsed);
    }
}
