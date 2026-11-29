package vn.phuc.pscore.auction.purchase;

import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

public final class AuctionPurchaseLockManager {

    private final ConcurrentHashMap<UUID, LockCell> locks =
            new ConcurrentHashMap<>();

    public LockHandle acquire(UUID listingId) {
        Objects.requireNonNull(listingId, "listingId");

        LockCell cell = locks.compute(listingId, (key, current) -> {
            LockCell selected = current == null
                    ? new LockCell()
                    : current;

            selected.users++;
            return selected;
        });

        boolean acquired = false;

        try {
            cell.lock.lock();
            acquired = true;
            return new LockHandle(listingId, cell, this);
        } finally {
            if (!acquired) {
                releaseReference(listingId, cell);
            }
        }
    }

    private void releaseReference(UUID listingId, LockCell cell) {
        locks.computeIfPresent(listingId, (key, current) -> {
            if (current != cell) {
                return current;
            }

            cell.users--;

            return cell.users == 0 ? null : cell;
        });
    }

    private static final class LockCell {
        private final ReentrantLock lock = new ReentrantLock();
        private int users;
    }

    public static final class LockHandle implements AutoCloseable {

        private final UUID listingId;
        private final LockCell cell;
        private final AuctionPurchaseLockManager owner;
        private boolean closed;

        private LockHandle(
                UUID listingId,
                LockCell cell,
                AuctionPurchaseLockManager owner
        ) {
            this.listingId = listingId;
            this.cell = cell;
            this.owner = owner;
        }

        @Override
        public void close() {
            if (closed) {
                return;
            }

            if (!cell.lock.isHeldByCurrentThread()) {
                throw new IllegalStateException(
                        "Lock must be released by its owning thread"
                );
            }

            closed = true;

            try {
                cell.lock.unlock();
            } finally {
                owner.releaseReference(listingId, cell);
            }
        }
    }
}
