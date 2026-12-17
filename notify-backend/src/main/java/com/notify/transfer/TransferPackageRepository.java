package com.notify.transfer;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** NTF-38: transfer packages, newest first for the managers' Transfers page. */
public interface TransferPackageRepository extends JpaRepository<TransferPackage, Long> {

    /** The case's latest package. NTF-33: a rejected package can be followed by a new one. */
    Optional<TransferPackage> findFirstByCaseIdOrderByIdDesc(UUID caseId);

    /** NTF-33: every package of the case, newest first, for its history. */
    List<TransferPackage> findByCaseIdOrderByIdDesc(UUID caseId);

    /** NTF-33: a package that was not rejected still counts as "already prepared". */
    boolean existsByCaseIdAndStatusNot(UUID caseId, TransferPackage.Status status);

    List<TransferPackage> findAllByOrderByRequestedAtDescIdDesc();

    /** NTF-33: two managers deciding the same transfer at once run one after the other. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select transfer from TransferPackage transfer where transfer.id = :id")
    Optional<TransferPackage> findForDecision(@Param("id") long id);
}
