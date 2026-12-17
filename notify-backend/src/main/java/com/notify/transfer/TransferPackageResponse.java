package com.notify.transfer;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

import com.notify.investigation.EvidenceCheck;

/** NTF-38: one transfer package, as the manager reviews it. Names are shown instead of auth subjects. */
public record TransferPackageResponse(
        long id,
        UUID caseId,
        long caseNumber,
        TransferPackage.Status status,
        String requestedByName,
        Instant requestedAt,
        Client client,
        Notice notice,
        Investigation investigation,
        List<Evidence> evidence,
        Decision decision) {

    public record Client(String policyNumber, String fullName, LocalDate birthDate, String city,
                         LocalDate dateOfDeath) {
    }

    public record Notice(long id, String fullName, LocalDate deathDate, String newspaper, LocalDate publishedOn,
                         String sourceUrl) {
    }

    public record Investigation(String closingNote, String closedByName, Instant closedAt) {
    }

    /** NTF-33: who approved or rejected the transfer, when and why; null while it waits for review. */
    public record Decision(String decidedByName, Instant decidedAt, String reason) {
    }

    public record Evidence(EvidenceCheck.Kind kind, String content, String addedByName, Instant addedAt) {
    }

    /** @param nameOf the staff member's name for an auth subject */
    static TransferPackageResponse of(TransferPackage transfer, Function<String, String> nameOf) {
        return new TransferPackageResponse(transfer.getId(), transfer.getCaseId(), transfer.getCaseNumber(),
                transfer.getStatus(), nameOf.apply(transfer.getRequestedBy()), transfer.getRequestedAt(),
                new Client(transfer.getClientPolicyNumber(), transfer.getClientFullName(),
                        transfer.getClientBirthDate(), transfer.getClientCity(), transfer.getClientDateOfDeath()),
                new Notice(transfer.getNoticeId(), transfer.getNoticeFullName(), transfer.getNoticeDeathDate(),
                        transfer.getNoticeNewspaper(), transfer.getNoticePublishedOn(), transfer.getNoticeSourceUrl()),
                new Investigation(transfer.getClosingNote(), nameOf.apply(transfer.getClosedBy()),
                        transfer.getClosedAt()),
                transfer.getEvidence().stream()
                        .map(item -> new Evidence(item.getKind(), item.getContent(), nameOf.apply(item.getAddedBy()),
                                item.getAddedAt()))
                        .toList(),
                transfer.getDecidedAt() == null ? null : new Decision(nameOf.apply(transfer.getDecidedBy()),
                        transfer.getDecidedAt(), transfer.getDecisionReason()));
    }
}
