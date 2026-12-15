package com.notify.match;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MatchDecisionRepository extends JpaRepository<MatchDecision, Long> {
    long countByMatch_Id(UUID matchId);
}
