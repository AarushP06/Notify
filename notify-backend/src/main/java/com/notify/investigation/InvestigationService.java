package com.notify.investigation;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.notify.account.UserAccount;
import com.notify.account.UserAccountRepository;
import com.notify.match.CandidateMatch;
import com.notify.match.CandidateMatchRepository;
import com.notify.transfer.TransferPackageRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * NTF-40 (US-03.3): resolves investigations (InvestigationService in UC-10, Figure 61). An investigation
 * is an NTF-46 case, so it is found by the candidate match ID. Closing as death confirmed and marking the
 * client record as deceased happen in one transaction: either both are saved or neither is.
 */
@Service
public class InvestigationService {

    private static final Logger log = LoggerFactory.getLogger(InvestigationService.class);

    private final CandidateMatchRepository matches;
    private final ReviewRecordRepository reviews;
    private final EvidenceCheckRepository evidence;
    private final UserAccountRepository accounts;
    private final TransferPackageRepository transfers;
    private final Clock clock;

    public InvestigationService(CandidateMatchRepository matches, ReviewRecordRepository reviews,
                                EvidenceCheckRepository evidence, UserAccountRepository accounts,
                                TransferPackageRepository transfers, Clock clock) {
        this.matches = matches;
        this.reviews = reviews;
        this.evidence = evidence;
        this.accounts = accounts;
        this.transfers = transfers;
        this.clock = clock;
    }

    /** The Investigations list: the newest 200 cases first, open and closed. */
    @Transactional(readOnly = true)
    public List<InvestigationSummary> list() {
        var cases = matches.findTop200ByOrderByCreatedAtDescCaseNumberDesc();
        Map<UUID, ReviewRecord> reviewed = reviews.findAllById(cases.stream().map(CandidateMatch::getId).toList())
                .stream().collect(Collectors.toMap(ReviewRecord::getCaseId, Function.identity()));
        return cases.stream().map(match -> {
            var review = reviewed.get(match.getId());
            return new InvestigationSummary(match.getId(), match.getCaseNumber(), match.getClient().getFullName(),
                    match.getClient().getPolicyNumber(), match.getScore(), match.getStatus(),
                    review == null ? ReviewStatus.IN_REVIEW : review.getStatus(),
                    review == null ? null : review.getOutcome(), match.getCreatedAt());
        }).toList();
    }

    @Transactional(readOnly = true)
    public InvestigationResponse find(UUID id) {
        var match = matches.findDetails(id).orElseThrow(InvestigationNotFoundException::new);
        return response(match, reviewOf(match));
    }

    /**
     * Closes the investigation with the chosen outcome. Only DEATH_CONFIRMED is supported here;
     * CLIENT_ALIVE is NTF-41 (US-03.4).
     */
    @Transactional
    public InvestigationResponse close(UUID id, CloseInvestigationRequest request, String performedBy) {
        if (request.outcome() != Outcome.DEATH_CONFIRMED) {
            throw new OutcomeNotSupportedException();
        }
        // The same row lock NTF-46 takes for a decision: a decision and a close never interleave.
        var match = matches.findForDecision(id).orElseThrow(InvestigationNotFoundException::new);
        var review = reviewOf(match);
        var now = clock.instant();

        // Scenario 2: without evidence this throws and nothing is saved, so the case stays open.
        review.closeAsDeathConfirmed(match.getStatus(), evidence.countByCaseId(id), request.closingNote().strip(),
                performedBy, now);
        reviews.saveAndFlush(review);

        // Scenario 1: the client record is marked as deceased, on the date the notice reports.
        match.getClient().recordDeath(match.getNotice().getDeathDate());

        // IDs only: no client names or notes in the application log.
        // NTF-38 (US-04.1): the employee then prepares the transfer package from the case page.
        // TODO: write to the activity history once activity_log is not limited to user accounts (UC-10 step 3.3).
        log.info("Case {} closed as death confirmed by {}", match.getCaseNumber(), performedBy);
        return response(match, review);
    }

    private ReviewRecord reviewOf(CandidateMatch match) {
        return reviews.findById(match.getId()).orElseGet(() -> new ReviewRecord(match.getId(), match.getCreatedAt()));
    }

    private InvestigationResponse response(CandidateMatch match, ReviewRecord review) {
        var closedByName = review.getClosedBy() == null ? null : accounts.findByAuthSubject(review.getClosedBy())
                .map(UserAccount::getFullName).orElse(review.getClosedBy());
        return InvestigationResponse.of(match, review, evidence.countByCaseId(match.getId()), closedByName,
                transfers.findFirstByCaseIdOrderByIdDesc(match.getId()).orElse(null), this::nameOf);
    }

    private String nameOf(String subject) {
        return subject == null ? null
                : accounts.findByAuthSubject(subject).map(UserAccount::getFullName).orElse(subject);
    }

    static class InvestigationNotFoundException extends RuntimeException {
    }

    static class OutcomeNotSupportedException extends RuntimeException {
    }
}
