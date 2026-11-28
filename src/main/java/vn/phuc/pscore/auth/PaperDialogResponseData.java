package vn.phuc.pscore.auth;

import java.util.Map;
import java.util.Objects;

public record PaperDialogResponseData(
        Map<String, String> values
) {
    public PaperDialogResponseData {
        Objects.requireNonNull(values);
        values = Map.copyOf(values);
    }

    public boolean contains(String id) {
        return values.containsKey(id);
    }

    public String get(String id) {
        return values.get(id);
    }

    public int size() {
        return values.size();
    }
}
