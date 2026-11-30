package vn.phuc.pscore.sell;

import java.util.Optional;

public final class SellPriceChangeResult {

    private final boolean changed;
    private final SellPriceEntry previous;
    private final SellPriceEntry current;
    private final boolean auditSaved;
    private final String message;

    public SellPriceChangeResult(
            boolean changed,
            SellPriceEntry previous,
            SellPriceEntry current,
            boolean auditSaved,
            String message
    ) {
        this.changed = changed;
        this.previous = previous;
        this.current = current;
        this.auditSaved = auditSaved;
        this.message = message == null ? "" : message;
    }

    public boolean isChanged() {
        return changed;
    }

    public Optional<SellPriceEntry> getPrevious() {
        return Optional.ofNullable(previous);
    }

    public Optional<SellPriceEntry> getCurrent() {
        return Optional.ofNullable(current);
    }

    public boolean isAuditSaved() {
        return auditSaved;
    }

    public String getMessage() {
        return message;
    }
}
