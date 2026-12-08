package vn.phuc.pscore.chat;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/** Shared access used by Pay, private messages and teleport requests. */
public final class ChatBlockAccess {

    private static final AtomicReference<ChatBlockRepository> ACTIVE =
            new AtomicReference<>();

    private ChatBlockAccess() {
    }

    public static void bind(ChatBlockRepository repository) {
        if (repository == null) {
            throw new IllegalArgumentException(
                    "ChatBlockRepository cannot be null."
            );
        }

        ACTIVE.set(repository);
    }

    public static void unbind(ChatBlockRepository repository) {
        if (repository != null) {
            ACTIVE.compareAndSet(repository, null);
        }
    }

    public static boolean isBlockedEitherWay(
            UUID firstId,
            UUID secondId
    ) {
        ChatBlockRepository repository = ACTIVE.get();

        return repository != null
                && repository.isBlockedEitherWay(firstId, secondId);
    }

    public static Optional<ChatBlockRepository.KnownPlayer> findPlayerByName(
            String name
    ) {
        return requireRepository().findPlayerByName(name);
    }

    public static boolean block(UUID blockerId, UUID blockedId) {
        return requireRepository().block(blockerId, blockedId);
    }

    public static boolean unblock(UUID blockerId, UUID blockedId) {
        return requireRepository().unblock(blockerId, blockedId);
    }

    private static ChatBlockRepository requireRepository() {
        ChatBlockRepository repository = ACTIVE.get();

        if (repository == null) {
            throw new IllegalStateException(
                    "Chat block service is not available."
            );
        }

        return repository;
    }
}
