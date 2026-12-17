package com.notify.report;

import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface RecordedSearchRepository extends JpaRepository<RecordedSearch, Long> {
    // Limit executions first, then fetch the bounded collection in one separate query.
    @Query("select s.id from RecordedSearch s where s.performedBy = :subject and s.executedAt >= :start "
            + "and s.executedAt < :end order by s.executedAt, s.id")
    List<Long> reportIds(String subject, Instant start, Instant end, org.springframework.data.domain.Pageable pageable);

    @EntityGraph(attributePaths = "notices")
    @Query("select distinct s from RecordedSearch s where s.id in :ids order by s.executedAt, s.id")
    List<RecordedSearch> reportRows(List<Long> ids);
}
