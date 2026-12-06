package vn.phuc.pscore.history;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

public interface HistoryRepository {

    void insert(
            Connection connection,
            HistoryEntry entry
    ) throws SQLException;

    /**
     * Chỉ thêm bản ghi nếu history_id chưa tồn tại.
     *
     * @return true nếu thêm mới, false nếu đã tồn tại.
     */
    boolean insertIfAbsent(
            Connection connection,
            HistoryEntry entry
    ) throws SQLException;

    List<HistoryEntry> findRecent(
            Connection connection,
            UUID playerId,
            HistoryCategory category,
            int limit,
            int offset
    ) throws SQLException;

    long count(
            Connection connection,
            UUID playerId,
            HistoryCategory category
    ) throws SQLException;
}
