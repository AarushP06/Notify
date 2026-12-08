package com.notify.transfer;

import java.time.Instant;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface TransferDestinationRepository extends JpaRepository<TransferDestination, Long> {

    Optional<TransferDestination> findFirstByOrderBySavedAtDescIdDesc();

    Optional<TransferDestination> findFirstBySavedAtLessThanEqualOrderBySavedAtDescIdDesc(Instant time);
}
