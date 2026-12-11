package com.ct.dailylog;

import com.ct.common.ApiException;
import com.ct.common.ErrorCode;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** Daily logs, read by project and day. */
public interface DailyLogRepository extends JpaRepository<DailyLog, Long>, JpaSpecificationExecutor<DailyLog> {

    @EntityGraph(attributePaths = "items")
    Optional<DailyLog> findByProjectIdAndLogDate(Long projectId, LocalDate logDate);

    /** A page's logs again, with their items (paging stays on the log alone). */
    @EntityGraph(attributePaths = "items")
    List<DailyLog> findByIdIn(Collection<Long> ids);

    /** The project's log for a day, or DAILY_LOG_NOT_FOUND. */
    default DailyLog getOrThrow(Long projectId, LocalDate logDate) {
        return findByProjectIdAndLogDate(projectId, logDate)
                .orElseThrow(() -> new ApiException(ErrorCode.DAILY_LOG_NOT_FOUND));
    }

    /** A log by id, or DAILY_LOG_NOT_FOUND. */
    default DailyLog getOrThrow(Long id) {
        return findById(id).orElseThrow(() -> new ApiException(ErrorCode.DAILY_LOG_NOT_FOUND));
    }

    /** Everything used on the project so far, per item and unit. */
    @Query("SELECT new com.ct.dailylog.UsedItem(i.item, i.unit, SUM(i.quantity)) "
            + "FROM DailyLog l JOIN l.items i WHERE l.projectId = :projectId GROUP BY i.item, i.unit")
    List<UsedItem> usedTotals(Long projectId);
}
