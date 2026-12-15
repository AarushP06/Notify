package com.notify.investigation;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

/** Evidence attached to cases. NTF-47 adds the create and list operations. */
public interface EvidenceCheckRepository extends JpaRepository<EvidenceCheck, Long> {

    long countByCaseId(UUID caseId);
}
