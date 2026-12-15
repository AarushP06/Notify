package com.notify.investigation;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.notify.match.CandidateMatch;

/** One investigation (an NTF-46 case) as the Close case page shows it (UC-10, Figures 65 and 66). */
public record InvestigationResponse(
        UUID id,
        long caseNumber,
        CandidateMatch.Status matchStatus,
        ReviewStatus status,
        Outcome outcome,
        long evidenceCount,
        String closingNote,
        String closedBy,
        String closedByName,
        Instant closedAt,
        ClientBlock client,
        NoticeBlock notice) {

    public record ClientBlock(String policyNumber, String fullName, LocalDate dateOfDeath,
                              boolean confirmedDeceased) {
    }

    public record NoticeBlock(long id, String fullName, LocalDate deathDate) {
    }

    static InvestigationResponse of(CandidateMatch match, ReviewRecord review, long evidenceCount,
                                    String closedByName) {
        var client = match.getClient();
        var notice = match.getNotice();
        return new InvestigationResponse(match.getId(), match.getCaseNumber(), match.getStatus(),
                review.getStatus(), review.getOutcome(), evidenceCount, review.getClosingNote(),
                review.getClosedBy(), closedByName, review.getClosedAt(),
                new ClientBlock(client.getPolicyNumber(), client.getFullName(), client.getDateOfDeath(),
                        client.getDateOfDeath() != null),
                new NoticeBlock(notice.getId(), notice.getFullName(), notice.getDeathDate()));
    }
}
