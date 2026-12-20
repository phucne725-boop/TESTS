package vn.phuc.pscore.bounty;

import vn.phuc.pscore.database.DatabaseManager;
import vn.phuc.pscore.economy.AccountNotFoundException;
import vn.phuc.pscore.economy.AccountSnapshot;
import vn.phuc.pscore.economy.EconomyTransaction;
import vn.phuc.pscore.economy.InsufficientFundsException;
import vn.phuc.pscore.economy.Money;
import vn.phuc.pscore.economy.SqliteAccountRepository;
import vn.phuc.pscore.economy.SqliteTransactionRepository;
import vn.phuc.pscore.economy.TransactionStatus;
import vn.phuc.pscore.economy.TransactionType;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Bounty operations keep balance changes and bounty rows atomic. */
public final class BountyService {

    private final DatabaseManager database;
    private final BountyRepository repository;

    private final SqliteAccountRepository accounts =
            new SqliteAccountRepository();

    private final SqliteTransactionRepository transactions =
            new SqliteTransactionRepository();

    public BountyService(
            DatabaseManager database,
            BountyRepository repository
    ) {
        this.database = database;
        this.repository = repository;
    }

    public BountyRepository.BountyEntry addBounty(
            UUID posterId,
            String posterName,
            UUID targetId,
            String targetName,
            Money amount
    ) {
        if (posterId == null || targetId == null) {
            throw new IllegalArgumentException(
                    "Player UUID cannot be null."
            );
        }

        if (posterId.equals(targetId)) {
            throw new IllegalArgumentException(
                    "Bạn không thể tự đặt bounty cho chính mình."
            );
        }

        validateAmount(amount);

        long now = Instant.now().getEpochSecond();

        return database.getTransactions().execute(connection -> {
            ensureAccount(connection, posterId, posterName, now);

            AccountSnapshot account = accounts.find(connection, posterId)
                    .orElseThrow(() -> new AccountNotFoundException(posterId));

            boolean debited = accounts.debit(
                    connection,
                    posterId,
                    amount,
                    now
            );

            if (!debited) {
                throw new InsufficientFundsException(
                        account.getBalance(),
                        amount
                );
            }

            BountyRepository.BountyEntry bounty = repository.add(
                    connection,
                    targetId,
                    targetName,
                    amount.getAmount(),
                    now
            );

            UUID transactionId = saveTransaction(
                    connection,
                    posterId,
                    targetId,
                    amount,
                    TransactionType.SYSTEM_DEDUCTION,
                    "Bounty placed on " + targetName,
                    now
            );
            repository.addContribution(
                    connection,
                    transactionId,
                    targetId,
                    posterId,
                    posterName,
                    amount.getAmount(),
                    now
            );

            return bounty;
        });
    }

    public Optional<BountyPayout> claimBounty(
            UUID targetId,
            String targetName,
            UUID killerId,
            String killerName
    ) {
        if (targetId == null
                || killerId == null
                || targetId.equals(killerId)) {
            return Optional.empty();
        }

        long now = Instant.now().getEpochSecond();

        return database.getTransactions().execute(connection -> {
            BountyRepository.BountyEntry current =
                    repository.find(connection, targetId);

            if (current == null || current.amount() <= 0L) {
                return Optional.empty();
            }

            ensureAccount(connection, killerId, killerName, now);

            AccountSnapshot killer = accounts.find(connection, killerId)
                    .orElseThrow(() -> new AccountNotFoundException(killerId));

            Money reward = Money.of(current.amount());
            Money newBalance = killer.getBalance().add(reward);

            updateBalance(
                    connection,
                    killerId,
                    newBalance.getAmount(),
                    now
            );

            BountyRepository.BountyEntry removed =
                    repository.remove(connection, targetId);

            if (removed == null) {
                throw new IllegalStateException(
                        "Bounty was already claimed."
                );
            }
            repository.markActiveContributions(connection, targetId, "CLAIMED");

            saveTransaction(
                    connection,
                    targetId,
                    killerId,
                    reward,
                    TransactionType.SYSTEM_REWARD,
                    "Bounty claimed from "
                            + (targetName == null
                            ? current.targetName()
                            : targetName),
                    now
            );

            return Optional.of(new BountyPayout(
                    targetId,
                    current.targetName(),
                    killerId,
                    killerName,
                    reward,
                    newBalance
            ));
        });
    }

    public Optional<BountyRepository.BountyEntry> getBounty(UUID targetId) {
        return repository.find(targetId);
    }

    public List<BountyRepository.BountyEntry> getTop(int limit) {
        return repository.top(limit);
    }

    public Optional<BountyRepository.KnownPlayer> findPlayerByName(
            String name
    ) {
        return repository.findPlayerByName(name);
    }

    private void ensureAccount(
            Connection connection,
            UUID playerId,
            String playerName,
            long timestamp
    ) throws SQLException {
        String sql = """
                INSERT OR IGNORE INTO player_accounts
                    (uuid, username, balance, created_at, updated_at)
                VALUES (?, ?, 0, ?, ?)
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, playerId.toString());
            statement.setString(2, playerName);
            statement.setLong(3, timestamp);
            statement.setLong(4, timestamp);
            statement.executeUpdate();
        }
    }

    private void updateBalance(
            Connection connection,
            UUID playerId,
            long balance,
            long timestamp
    ) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                UPDATE player_accounts
                SET balance = ?, updated_at = ?
                WHERE uuid = ?
                """)) {

            statement.setLong(1, balance);
            statement.setLong(2, timestamp);
            statement.setString(3, playerId.toString());

            if (statement.executeUpdate() != 1) {
                throw new AccountNotFoundException(playerId);
            }
        }
    }

    private UUID saveTransaction(
            Connection connection,
            UUID sourceId,
            UUID targetId,
            Money amount,
            TransactionType type,
            String description,
            long timestamp
    ) {
        UUID transactionId = UUID.randomUUID();

        transactions.insert(
                connection,
                new EconomyTransaction(
                        transactionId,
                        sourceId,
                        targetId,
                        amount,
                        type,
                        TransactionStatus.PENDING,
                        description,
                        Instant.ofEpochSecond(timestamp)
                )
        );

        transactions.updateStatus(
                connection,
                transactionId,
                TransactionStatus.COMPLETED,
                timestamp
        );
        return transactionId;
    }

    private void validateAmount(Money amount) {
        if (amount == null || amount.isZero()) {
            throw new IllegalArgumentException(
                    "Bounty amount must be positive."
            );
        }
    }

    public record BountyPayout(
            UUID targetId,
            String targetName,
            UUID killerId,
            String killerName,
            Money amount,
            Money killerBalance
    ) {
    }
}
