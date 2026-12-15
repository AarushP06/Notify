package com.notify.match;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import com.notify.notice.ObituaryNotice;

/** One response is enough to render the two comparison panels and decision state. */
public record MatchResponse(UUID id, long caseNumber, int score, MatchStrength strength,
                            CandidateMatch.Status status, UUID assignedTo, Instant createdAt,
                            Instant decidedAt, String decidedBy, String decidedByName, String decisionReason,
                            ClientBlock client, NoticeBlock notice,
                            List<MatchComparisonService.ComparedField> comparedFields) {
    public record ClientBlock(UUID id, String policyNumber, String fullName, LocalDate birthDate,
                              String city, String spouseName, ClientRecord.PolicyStatus policyStatus,
                              LocalDate dateOfDeath) { }

    public record NoticeBlock(long id, String fullName, Integer birthYear, LocalDate birthDate,
                              String city, String spouseName, LocalDate deathDate, String newspaper,
                              LocalDate publishedOn, String sourceUrl, String noticeText) { }

    static MatchResponse from(CandidateMatch match, MatchComparisonService comparison, String decidedByName) {
        ClientRecord client = match.getClient();
        ObituaryNotice notice = match.getNotice();
        return new MatchResponse(match.getId(), match.getCaseNumber(), match.getScore(),
                MatchStrength.fromScore(match.getScore()), match.getStatus(), match.getAssignedTo(),
                match.getCreatedAt(), match.getDecidedAt(), match.getDecidedBy(), decidedByName, match.getDecisionReason(),
                new ClientBlock(client.getId(), client.getPolicyNumber(), client.getFullName(),
                        client.getBirthDate(), client.getCity(), client.getSpouseName(),
                        client.getPolicyStatus(), client.getDateOfDeath()),
                new NoticeBlock(notice.getId(), notice.getFullName(), notice.getBirthYear(),
                        notice.getBirthDate(), notice.getCity(), notice.getSpouseName(), notice.getDeathDate(),
                        notice.getNewspaper(), notice.getPublishedOn(), notice.getSourceUrl(), notice.getNoticeText()),
                comparison.compare(client, notice));
    }
}
