package com.notify.transfer;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TransferDestinationService {

    private final TransferDestinationRepository repository;
    private final Clock clock;

    @Autowired
    public TransferDestinationService(TransferDestinationRepository repository) {
        this(repository, Clock.systemUTC());
    }

    TransferDestinationService(TransferDestinationRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Optional<TransferDestination> current() {
        return repository.findFirstByOrderBySavedAtDescIdDesc();
    }

    /**
     * The destination for a transfer approved at {@code approvedAt}: the last one saved at or before
     * that time. Transfer approval uses this, so a new destination only applies to transfers
     * approved after it was saved.
     */
    @Transactional(readOnly = true)
    public Optional<TransferDestination> destinationForTransferApprovedAt(Instant approvedAt) {
        return repository.findFirstBySavedAtLessThanEqualOrderBySavedAtDescIdDesc(approvedAt);
    }

    /** Saves a new destination. An address that does not match the method's format is refused. */
    @Transactional
    public TransferDestination save(TransferDestinationRequest request, String savedBy) {
        String address = request.address().strip();
        if (!request.method().accepts(address)) {
            throw new InvalidTransferDestinationException("address", request.method().formatMessage());
        }
        return repository.saveAndFlush(
                new TransferDestination(request.team(), request.method(), address, savedBy, Instant.now(clock)));
    }
}
