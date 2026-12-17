package com.notify.match;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface MatchDecisionRepository extends JpaRepository<MatchDecision, Long> {
    long countByMatch_Id(UUID matchId);

    List<MatchDecision> findByMatch_IdOrderByDecidedAtDescIdDesc(UUID matchId);

    // Only to-one relationships: each audit decision appears once, including repeated NOT_SURE choices.
    @EntityGraph(attributePaths = {"match", "match.client"})
    @Query("select d from MatchDecision d where d.decidedBy = :subject "
            + "and d.decidedAt >= :start and d.decidedAt < :end order by d.decidedAt, d.id")
    List<MatchDecision> reportDecisions(String subject, Instant start, Instant end);
}
