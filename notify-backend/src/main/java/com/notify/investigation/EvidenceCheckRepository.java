package com.notify.investigation;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

/** Evidence attached to cases. NTF-47 adds the create and list operations. */
public interface EvidenceCheckRepository extends JpaRepository<EvidenceCheck, Long> {

    long countByCaseId(UUID caseId);

    /** NTF-38: a case's evidence in the order it was added, for its transfer package. */
    List<EvidenceCheck> findByCaseIdOrderByAddedAtAscIdAsc(UUID caseId);

    /** NTF-47: newest first, for the case page. */
    List<EvidenceCheck> findByCaseIdOrderByAddedAtDescIdDesc(UUID caseId);
}
