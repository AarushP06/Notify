package com.notify.statistics;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import com.notify.account.UserAccountRepository;
import com.notify.security.Role;
import org.springframework.security.core.Authentication;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class StatisticsController {
    private final StatisticsRepository repository;
    private final UserAccountRepository accounts;
    private final Clock clock;

    public StatisticsController(StatisticsRepository repository, UserAccountRepository accounts, Clock clock) {
        this.repository = repository;
        this.accounts = accounts;
        this.clock = clock;
    }

    @GetMapping("/workload")
    public ResponseEntity<WorkloadResponse> workload(@RequestParam(required = false) String sort) {
        String selected = sort == null ? "openDesc" : sort;
        if (!selected.equals("openDesc") && !selected.equals("openAsc")) {
            return ResponseEntity.badRequest().build();
        }
        Comparator<EmployeeWorkload> byCount = Comparator.comparingLong(EmployeeWorkload::openInvestigations);
        if (selected.equals("openDesc")) byCount = byCount.reversed();
        var activeEmployees = accounts.findByRoleAndActiveTrue(Role.EMPLOYEE);
        var metricsByEmployee = repository.workloadByEmployee(
                activeEmployees.stream().map(account -> account.getId()).toList());
        var employees = activeEmployees.stream()
                .map(account -> {
                    var metrics = Objects.requireNonNull(metricsByEmployee.get(account.getId()));
                    return new EmployeeWorkload(account.getId(), account.getFullName(),
                            metrics.openInvestigations(), metrics.transfers(), metrics.avgDays());
                })
                .sorted(byCount
                        .thenComparing(EmployeeWorkload::fullName, String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(EmployeeWorkload::id))
                .toList();
        var totals = repository.workloadTotals();
        long openCases = employees.stream().mapToLong(EmployeeWorkload::openInvestigations).sum()
                + totals.unassigned();
        boolean sample = repository.sample();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new WorkloadResponse(employees, openCases,
                        new WorkloadSummary(openCases, totals.pendingTransfers(), totals.unassigned(),
                                totals.olderThan7Days(), totals.closedThisWeek(), totals.closedLastWeek()),
                        totals.transfersByStatus(), sample,
                        sample ? LocalDate.now(clock) : null));
    }

    public record EmployeeWorkload(UUID id, String fullName, long openInvestigations,
                                   long transfers, double avgDays) { }

    public record WorkloadSummary(long openCases, long pendingTransfers, long unassigned,
                                  long olderThan7Days, long closedThisWeek, long closedLastWeek) { }

    public record WorkloadResponse(List<EmployeeWorkload> employees, long totalOpen,
                                   WorkloadSummary summary,
                                   List<StatisticsRepository.TransferStatusCount> transfersByStatus,
                                   boolean sample, LocalDate lastUpdated) { }

    @GetMapping("/statistics/overview")
    public ResponseEntity<OverviewResponse> overview(@RequestParam(required = false) String period,
                                                     Authentication authentication) {
        Period selected;
        try {
            selected = Period.from(period == null ? "30d" : period);
        } catch (IllegalArgumentException exception) {
            return ResponseEntity.badRequest().build();
        }
        var counts = repository.overview(selected, Role.of(authentication));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new OverviewResponse(counts.collectedNotices(), counts.candidateMatches(),
                        counts.openInvestigations(), counts.avgDaysToClose(), counts.previousCollectedNotices(),
                        counts.previousCandidateMatches(), counts.previousOpenInvestigations(),
                        counts.previousAvgDaysToClose(), counts.casesAssigned(), counts.casesClosed(),
                        counts.deathConfirmed(), counts.previousCasesAssigned(), counts.previousCasesClosed(),
                        counts.previousDeathConfirmed(), counts.series(), counts.matchBreakdown(),
                        counts.funnel(), counts.previousFunnel(), counts.lastUpdated(),
                        counts.collectedNotices() > 0, counts.sample(), counts.sourceIssue()));
    }

    public record OverviewResponse(long collectedNotices, long candidateMatches, long openInvestigations,
                                   Double avgDaysToClose, Long previousCollectedNotices,
                                   Long previousCandidateMatches, Long previousOpenInvestigations,
                                   Double previousAvgDaysToClose, long casesAssigned, long casesClosed,
                                   long deathConfirmed, Long previousCasesAssigned, Long previousCasesClosed,
                                   Long previousDeathConfirmed, List<StatisticsRepository.Point> series,
                                   StatisticsRepository.MatchBreakdown matchBreakdown,
                                   StatisticsRepository.Funnel funnel, StatisticsRepository.Funnel previousFunnel,
                                   LocalDate lastUpdated, boolean hasData, boolean sample,
                                   StatisticsRepository.SourceIssue sourceIssue) {
    }
}
