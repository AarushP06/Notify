package com.notify.transfer;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import com.notify.investigation.EvidenceCheckRepository;
import com.notify.investigation.Outcome;
import com.notify.investigation.ReviewRecordRepository;
import com.notify.investigation.ReviewStatus;
import com.notify.match.CandidateMatchRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * NTF-38 (US-04.1): prepares the transfer package for a case closed as death confirmed and sends it to
 * the managers for review. Approving it (and sending it to the NTF-24 destination) is NTF-33.
 */
@Service
public class TransferPackageService {

    private static final Logger log = LoggerFactory.getLogger(TransferPackageService.class);

    private final CandidateMatchRepository matches;
    private final ReviewRecordRepository reviews;
    private final EvidenceCheckRepository evidence;
    private final TransferPackageRepository packages;
    private final Clock clock;

    public TransferPackageService(CandidateMatchRepository matches, ReviewRecordRepository reviews,
                                  EvidenceCheckRepository evidence, TransferPackageRepository packages, Clock clock) {
        this.matches = matches;
        this.reviews = reviews;
        this.evidence = evidence;
        this.packages = packages;
        this.clock = clock;
    }

    /**
     * Scenario 1: creates the package with the client details, the evidence and the obituary notice.
     *
     * @throws CaseNotFoundException       if the case does not exist
     * @throws DeathNotConfirmedException  if the case is not closed as death confirmed (Scenario 2);
     *                                     nothing is created
     * @throws AlreadyPreparedException    if the case already has a package
     */
    @Transactional
    public TransferPackage prepare(UUID caseId, String requestedBy) {
        // The same row lock as NTF-40's close: two requests for one case run one after the other.
        var match = matches.findForDecision(caseId).orElseThrow(CaseNotFoundException::new);
        var review = reviews.findById(caseId)
                .filter(record -> record.getStatus() == ReviewStatus.CLOSED
                        && record.getOutcome() == Outcome.DEATH_CONFIRMED)
                .orElseThrow(DeathNotConfirmedException::new);
        if (packages.existsByCaseId(caseId)) {
            throw new AlreadyPreparedException();
        }
        var saved = packages.saveAndFlush(new TransferPackage(match, review,
                evidence.findByCaseIdOrderByAddedAtAscIdAsc(caseId), requestedBy, clock.instant()));
        // IDs only: no client names in the application log.
        log.info("Transfer package {} prepared for case {} by {}", saved.getId(), match.getCaseNumber(), requestedBy);
        return saved;
    }

    @Transactional(readOnly = true)
    public List<TransferPackage> list() {
        return packages.findAllByOrderByRequestedAtDescIdDesc();
    }

    @Transactional(readOnly = true)
    public TransferPackage find(long id) {
        return packages.findById(id).orElseThrow(TransferNotFoundException::new);
    }

    static class CaseNotFoundException extends RuntimeException {
    }

    static class DeathNotConfirmedException extends RuntimeException {
    }

    static class AlreadyPreparedException extends RuntimeException {
    }

    static class TransferNotFoundException extends RuntimeException {
    }
}
