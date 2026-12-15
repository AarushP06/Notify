package com.notify.match;

import java.util.Optional;
import java.util.UUID;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CandidateMatchRepository extends JpaRepository<CandidateMatch, UUID> {
    @EntityGraph(attributePaths = {"notice", "client"})
    @Query("select match from CandidateMatch match where match.id = :id")
    Optional<CandidateMatch> findDetails(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select match from CandidateMatch match where match.id = :id")
    Optional<CandidateMatch> findForDecision(@Param("id") UUID id);
}
