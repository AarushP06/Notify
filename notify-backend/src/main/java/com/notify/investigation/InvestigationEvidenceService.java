package com.notify.investigation;

import java.net.URI;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.notify.account.UserAccount;
import com.notify.account.UserAccountRepository;
import com.notify.match.CandidateMatchRepository;
import com.notify.match.MatchDecision;
import com.notify.match.MatchDecisionRepository;
import com.notify.transfer.TransferPackage;
import com.notify.transfer.TransferPackageRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Notes, links and the case timeline. The candidate row lock also serializes closing and adding evidence. */
@Service
public class InvestigationEvidenceService {
    private final CandidateMatchRepository matches;
    private final ReviewRecordRepository reviews;
    private final EvidenceCheckRepository evidence;
    private final MatchDecisionRepository decisions;
    private final UserAccountRepository accounts;
    private final TransferPackageRepository transfers;
    private final Clock clock;

    public InvestigationEvidenceService(CandidateMatchRepository matches, ReviewRecordRepository reviews,
            EvidenceCheckRepository evidence, MatchDecisionRepository decisions,
            UserAccountRepository accounts, TransferPackageRepository transfers, Clock clock) {
        this.matches = matches;
        this.reviews = reviews;
        this.evidence = evidence;
        this.decisions = decisions;
        this.accounts = accounts;
        this.transfers = transfers;
        this.clock = clock;
    }

    @Transactional
    public EvidenceResponse add(UUID caseId, AddEvidenceRequest request, String subject) {
        matches.findForDecision(caseId).orElseThrow(InvestigationService.InvestigationNotFoundException::new);
        if (reviews.findById(caseId).filter(review -> !review.isOpen()).isPresent()) {
            throw new CaseClosedException();
        }
        EvidenceCheck.Kind kind = switch (request.kind()) {
            case "NOTE" -> EvidenceCheck.Kind.NOTE;
            case "LINK" -> EvidenceCheck.Kind.LINK;
            default -> throw new InvalidEvidenceException("Choose Note or Link.");
        };
        String content = request.content();
        if (content == null || content.strip().isEmpty() || content.length() > 2000) {
            throw new InvalidEvidenceException("Enter content of at most 2000 characters.");
        }
        if (kind == EvidenceCheck.Kind.LINK && !validLink(content)) {
            throw new InvalidEvidenceException("Enter an HTTPS link or a notice path.");
        }
        var saved = evidence.saveAndFlush(new EvidenceCheck(caseId, kind, content, subject, clock.instant()));
        return EvidenceResponse.of(saved, authorName(subject));
    }

    @Transactional(readOnly = true)
    public List<EvidenceResponse> evidence(UUID caseId) {
        requireCase(caseId);
        return evidence.findByCaseIdOrderByAddedAtDescIdDesc(caseId).stream()
                .map(item -> EvidenceResponse.of(item, authorName(item.getAddedBy()))).toList();
    }

    @Transactional(readOnly = true)
    public List<HistoryEntry> history(UUID caseId) {
        var match = matches.findById(caseId).orElseThrow(InvestigationService.InvestigationNotFoundException::new);
        List<HistoryEntry> entries = new ArrayList<>();
        entries.add(new HistoryEntry(HistoryEntry.Type.MATCH_FOUND, "Match found by system", null,
                match.getCreatedAt(), null));
        for (MatchDecision decision : decisions.findByMatch_IdOrderByDecidedAtDescIdDesc(caseId)) {
            String title = switch (decision.getDecision()) {
                case SAME_PERSON -> "Marked as same person";
                case DIFFERENT_PERSON -> "Marked as different person";
                case NOT_SURE -> "Marked as not sure";
            };
            entries.add(new HistoryEntry(HistoryEntry.Type.MATCH_DECISION, title, decision.getReason(),
                    decision.getDecidedAt(), authorName(decision.getDecidedBy())));
        }
        for (EvidenceCheck item : evidence.findByCaseIdOrderByAddedAtDescIdDesc(caseId)) {
            boolean note = item.getKind() == EvidenceCheck.Kind.NOTE;
            entries.add(new HistoryEntry(note ? HistoryEntry.Type.NOTE_ADDED : HistoryEntry.Type.EVIDENCE_ADDED,
                    note ? "Note added" : "Evidence added", item.getContent(), item.getAddedAt(),
                    authorName(item.getAddedBy())));
        }
        var current = reviews.findById(caseId).filter(review -> !review.isOpen());
        current.ifPresent(review ->
                entries.add(new HistoryEntry(HistoryEntry.Type.CASE_CLOSED,
                        review.getOutcome() == Outcome.DEATH_CONFIRMED
                                ? "Case closed: death confirmed" : "Case closed: client alive",
                        review.getClosingNote(), review.getClosedAt(), authorName(review.getClosedBy()))));
        // NTF-33: each transfer package, its decision, and the closing a rejection undid (the package keeps it).
        for (TransferPackage transfer : transfers.findByCaseIdOrderByIdDesc(caseId)) {
            boolean currentClosing = current.map(review -> transfer.getClosedAt().equals(review.getClosedAt()))
                    .orElse(false);
            if (!currentClosing) {
                entries.add(new HistoryEntry(HistoryEntry.Type.CASE_CLOSED, "Case closed: death confirmed",
                        transfer.getClosingNote(), transfer.getClosedAt(), authorName(transfer.getClosedBy())));
            }
            entries.add(new HistoryEntry(HistoryEntry.Type.TRANSFER_PREPARED, "Transfer prepared for review", null,
                    transfer.getRequestedAt(), authorName(transfer.getRequestedBy())));
            if (transfer.getStatus() == TransferPackage.Status.APPROVED) {
                entries.add(new HistoryEntry(HistoryEntry.Type.TRANSFER_APPROVED, "Transfer approved",
                        transfer.getDecisionReason(), transfer.getDecidedAt(), authorName(transfer.getDecidedBy())));
            } else if (transfer.getStatus() == TransferPackage.Status.REJECTED) {
                entries.add(new HistoryEntry(HistoryEntry.Type.TRANSFER_REJECTED,
                        "Transfer rejected: investigation reopened", transfer.getDecisionReason(),
                        transfer.getDecidedAt(), authorName(transfer.getDecidedBy())));
            }
        }
        entries.sort(Comparator.comparing(HistoryEntry::timestamp).reversed());
        return entries;
    }

    private void requireCase(UUID caseId) {
        if (!matches.existsById(caseId)) throw new InvestigationService.InvestigationNotFoundException();
    }

    private String authorName(String subject) {
        if (subject == null) return null;
        return accounts.findByAuthSubject(subject).map(UserAccount::getFullName).orElse(subject);
    }

    private static boolean validLink(String value) {
        if (value.matches("/notices/[0-9]+")) return true;
        try {
            URI uri = URI.create(value);
            return "https".equals(uri.getScheme()) && uri.getHost() != null
                    && !uri.getHost().isBlank() && uri.getUserInfo() == null;
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    static class CaseClosedException extends RuntimeException { }
    static class InvalidEvidenceException extends RuntimeException {
        InvalidEvidenceException(String message) { super(message); }
    }
}
