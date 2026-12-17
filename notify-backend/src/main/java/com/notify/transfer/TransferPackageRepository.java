package com.notify.transfer;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

/** NTF-38: transfer packages, newest first for the managers' Transfers page. */
public interface TransferPackageRepository extends JpaRepository<TransferPackage, Long> {

    Optional<TransferPackage> findByCaseId(UUID caseId);

    boolean existsByCaseId(UUID caseId);

    List<TransferPackage> findAllByOrderByRequestedAtDescIdDesc();
}
