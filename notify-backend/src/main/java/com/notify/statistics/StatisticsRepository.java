package com.notify.statistics;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import com.notify.security.Role;

public interface StatisticsRepository {
    Counts overview(Period period, Role role);

    // A real source can fetch all employee metrics in one grouped query.
    Map<UUID, EmployeeMetrics> workloadByEmployee(List<UUID> employeeIds);

    record EmployeeMetrics(long openInvestigations, long transfers, double avgDays) { }

    WorkloadTotals workloadTotals();

    boolean sample();

    record WorkloadTotals(long pendingTransfers, long unassigned, long olderThan7Days,
                          long closedThisWeek, long closedLastWeek,
                          List<TransferStatusCount> transfersByStatus) { }

    record TransferStatusCount(TransferStatus status, long count) { }

    enum TransferStatus { WAITING_FOR_APPROVAL, SENT_TO_POLICY_ADMINISTRATION, REJECTED, RECALLED }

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
