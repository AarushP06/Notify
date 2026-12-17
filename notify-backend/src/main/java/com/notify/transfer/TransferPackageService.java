package com.notify.transfer;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import com.notify.account.UserAccount;
import com.notify.account.UserAccountRepository;
import com.notify.investigation.EvidenceCheckRepository;
import com.notify.investigation.Outcome;
import com.notify.investigation.ReviewRecordRepository;
import com.notify.investigation.ReviewStatus;
import com.notify.match.CandidateMatchRepository;
import com.notify.notification.NotificationService;
import com.notify.notification.StaffNotification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * NTF-38 (US-04.1): prepares the transfer package for a case closed as death confirmed and sends it to
 * the managers for review. NTF-33 (US-04.2): a manager approves or rejects it, and the employee who
 * prepared it is notified. Sending an approved transfer to the NTF-24 destination is NTF-20.
 */
@Service
public class TransferPackageService {

    private static final Logger log = LoggerFactory.getLogger(TransferPackageService.class);

    /** Longest rejection reason, the size of the decision_reason column. */
    static final int MAX_REASON_LENGTH = 1000;

    private final CandidateMatchRepository matches;
    private final ReviewRecordRepository reviews;
    private final EvidenceCheckRepository evidence;
    private final TransferPackageRepository packages;
    private final NotificationService notifications;
    private final UserAccountRepository accounts;
    private final Clock clock;

    public TransferPackageService(CandidateMatchRepository matches, ReviewRecordRepository reviews,
                                  EvidenceCheckRepository evidence, TransferPackageRepository packages,
                                  NotificationService notifications, UserAccountRepository accounts, Clock clock) {
        this.matches = matches;
        this.reviews = reviews;
        this.evidence = evidence;
        this.packages = packages;
        this.notifications = notifications;
        this.accounts = accounts;
        this.clock = clock;
    }

    /**
     * Scenario 1: creates the package with the client details, the evidence and the obituary notice.
     *
     * @throws CaseNotFoundException       if the case does not exist
     * @throws DeathNotConfirmedException  if the case is not closed as death confirmed (Scenario 2);
     *                                     nothing is created
     * @throws AlreadyPreparedException    if the case already has a package that was not rejected
     */
    @Transactional
    public TransferPackage prepare(UUID caseId, String requestedBy) {
        // The same row lock as NTF-40's close: two requests for one case run one after the other.
        var match = matches.findForDecision(caseId).orElseThrow(CaseNotFoundException::new);
        var review = reviews.findById(caseId)
                .filter(record -> record.getStatus() == ReviewStatus.CLOSED
                        && record.getOutcome() == Outcome.DEATH_CONFIRMED)
                .orElseThrow(DeathNotConfirmedException::new);
        // NTF-33: after a rejection the case is reopened, and once closed again a new package can be prepared.
        if (packages.existsByCaseIdAndStatusNot(caseId, TransferPackage.Status.REJECTED)) {
            throw new AlreadyPreparedException();
        }
        TransferPackage saved;
        try {
            saved = packages.saveAndFlush(new TransferPackage(match, review,
                    evidence.findByCaseIdOrderByAddedAtAscIdAsc(caseId), requestedBy, clock.instant()));
        } catch (DataIntegrityViolationException raced) {
            // Two requests for the same case at once: the unique index lets only one package through.
            throw new AlreadyPreparedException();
        }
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

    /**
     * NTF-33 Scenario 1: the transfer is marked approved and the employee who prepared it is notified.
     *
     * @throws TransferNotFoundException                if the transfer does not exist
     * @throws TransferPackage.AlreadyDecidedException  if it was already approved or rejected
     * @throws OwnTransferException                     if the manager prepared it; another manager must review it
     */
    @Transactional
    public TransferPackage approve(long id, String manager) {
        var transfer = packages.findForDecision(id).orElseThrow(TransferNotFoundException::new);
        // "No client is moved without a review": the one who prepared the package cannot also approve it.
        if (transfer.getStatus() == TransferPackage.Status.PENDING_APPROVAL && manager.equals(transfer.getRequestedBy())) {
            throw new OwnTransferException();
        }
        transfer.approve(manager, clock.instant());
        packages.saveAndFlush(transfer);
        notifications.send(transfer.getRequestedBy(), StaffNotification.Kind.TRANSFER_APPROVED,
                "Your transfer for case #%d (%s) was approved by %s."
                        .formatted(transfer.getCaseNumber(), transfer.getClientFullName(), nameOf(manager)),
                "/investigations/" + transfer.getCaseId());
        log.info("Transfer package {} for case {} approved by {}", id, transfer.getCaseNumber(), manager);
        return transfer;
    }

    /**
     * NTF-33 Scenario 2: the transfer is marked rejected with the manager's reason, the investigation is
     * reopened (the reason is in its history and on the case page), and the employee is notified.
     *
     * @throws InvalidReasonException                   if the reason is blank or too long; nothing changes
     * @throws TransferNotFoundException                if the transfer does not exist
     * @throws TransferPackage.AlreadyDecidedException  if it was already approved or rejected
     */
    @Transactional
    public TransferPackage reject(long id, String reason, String manager) {
        var text = reason == null ? "" : reason.strip();
        if (text.isEmpty()) throw new InvalidReasonException("Give a reason for rejecting this transfer.");
        if (text.length() > MAX_REASON_LENGTH) {
            throw new InvalidReasonException("The reason must be at most %d characters.".formatted(MAX_REASON_LENGTH));
        }
        var transfer = packages.findForDecision(id).orElseThrow(TransferNotFoundException::new);
        var now = clock.instant();
        transfer.reject(text, manager, now);
        packages.saveAndFlush(transfer);

        // The same case lock as NTF-40's close, so a close and a reopen never interleave.
        var match = matches.findForDecision(transfer.getCaseId()).orElseThrow(CaseNotFoundException::new);
        reviews.findById(transfer.getCaseId()).ifPresent(review -> {
            review.reopen(now);
            reviews.saveAndFlush(review);
        });
        // The death is no longer confirmed: remove the date NTF-40 recorded when the case was closed.
        match.getClient().clearRecordedDeath(transfer.getClientDateOfDeath());

        notifications.send(transfer.getRequestedBy(), StaffNotification.Kind.TRANSFER_REJECTED,
                "Your transfer for case #%d (%s) was rejected by %s: %s The investigation is open again."
                        .formatted(transfer.getCaseNumber(), transfer.getClientFullName(), nameOf(manager),
                                sentence(text)),
                "/investigations/" + transfer.getCaseId());
        // IDs only: the reason can name the client, so it stays out of the application log.
        log.info("Transfer package {} for case {} rejected by {}; case reopened", id, transfer.getCaseNumber(), manager);
        return transfer;
    }

    /** The reason as a sentence: one final period, never two. */
    static String sentence(String text) {
        return text.matches("(?s).*[.!?]$") ? text : text + ".";
    }

    private String nameOf(String subject) {
        return accounts.findByAuthSubject(subject).map(UserAccount::getFullName).orElse("a manager");
    }

    static class CaseNotFoundException extends RuntimeException {
    }

    static class DeathNotConfirmedException extends RuntimeException {
    }

    static class AlreadyPreparedException extends RuntimeException {
    }

    static class TransferNotFoundException extends RuntimeException {
    }

    static class OwnTransferException extends RuntimeException {
    }

    static class InvalidReasonException extends RuntimeException {
        InvalidReasonException(String message) {
            super(message);
        }
    }
}
