package vn.phuc.pscore.database;

import vn.phuc.pscore.economy.TransactionType;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

public final class DatabaseTransactionRecoveryService {

    private static final List<TransactionType> ECONOMY_TYPES = List.of(
            TransactionType.PLAYER_TRANSFER,
            TransactionType.SHOP_PURCHASE,
            TransactionType.SYSTEM_REWARD,
            TransactionType.SERVER_SELL
    );

    private final DatabaseTransactionRunner transactions;

    public DatabaseTransactionRecoveryService(
            DatabaseTransactionRunner transactions
    ) {
        this.transactions = transactions;
    }

    public int inspectPendingEconomyTransactions() {
        return transactions.execute(this::countPendingInsideTransaction);
    }

    private int countPendingInsideTransaction(Connection connection)
            throws SQLException {
        String placeholders = String.join(
                ",",
                java.util.Collections.nCopies(ECONOMY_TYPES.size(), "?")
        );

        String sql = """
                SELECT COUNT(*)
                FROM transaction_journal
                WHERE status = 'PENDING'
                  AND transaction_type IN (%s)
                """.formatted(placeholders);

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int index = 0; index < ECONOMY_TYPES.size(); index++) {
                statement.setString(
                        index + 1,
                        ECONOMY_TYPES.get(index).name()
                );
            }

            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? result.getInt(1) : 0;
            }
        }
    }
}
