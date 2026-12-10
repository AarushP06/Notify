package com.notify.statistics;

import java.time.LocalDate;
import java.util.List;
import com.notify.security.Role;

public interface StatisticsRepository {
    Counts overview(Period period, Role role);

    record Counts(long collectedNotices, long candidateMatches, long openInvestigations,
                  Double avgDaysToClose, Long previousCollectedNotices, Long previousCandidateMatches,
                  Long previousOpenInvestigations, Double previousAvgDaysToClose,
                  long casesAssigned, long casesClosed, long deathConfirmed,
                  Long previousCasesAssigned, Long previousCasesClosed, Long previousDeathConfirmed,
                  List<Point> series, MatchBreakdown matchBreakdown, Funnel funnel, Funnel previousFunnel,
                  LocalDate lastUpdated, boolean sample, SourceIssue sourceIssue) {
    }

    // date is the inclusive end of the bucket; startDate is its inclusive start.
    record Point(LocalDate startDate, LocalDate date, long notices, long matches,
                 long assigned, long closed, long confirmed) {
    }

    record MatchBreakdown(long transferred, long deathConfirmed, long underReview,
                          long falsePositive, long notReviewedYet) {
    }

    record Funnel(long matchesAssigned, long reviewed, long deathConfirmed, long transferred) {
    }

    record SourceIssue(String source, LocalDate date) {
    }
}
