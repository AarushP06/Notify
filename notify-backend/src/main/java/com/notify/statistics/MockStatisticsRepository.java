package com.notify.statistics;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import com.notify.security.Role;

class MockStatisticsRepository implements StatisticsRepository {
    @Override
    public Map<UUID, EmployeeMetrics> workloadByEmployee(List<UUID> employeeIds) {
        return employeeIds.stream().collect(Collectors.toUnmodifiableMap(id -> id, id ->
                new EmployeeMetrics(1 + Math.floorMod(id.hashCode(), 9),
                        Math.floorMod(id.hashCode() >>> 4, 3),
                        3.0 + Math.floorMod(id.hashCode() >>> 8, 30) / 10.0)));
    }

    @Override
    public WorkloadTotals workloadTotals() {
        return new WorkloadTotals(2, 3, 3, 8, 6, List.of(
                new TransferStatusCount(TransferStatus.WAITING_FOR_APPROVAL, 2),
                new TransferStatusCount(TransferStatus.SENT_TO_POLICY_ADMINISTRATION, 14),
                new TransferStatusCount(TransferStatus.REJECTED, 1),
                new TransferStatusCount(TransferStatus.RECALLED, 1)));
    }

    @Override
    public boolean sample() {
        return true;
    }

    private static final int[] WEEKDAY_WEIGHTS = {95, 110, 125, 120, 100, 55, 45};
    private static final int[] WAVE = {0, 12, -9, 7, -5, 11, -7, 4};
    private final Clock clock;

    MockStatisticsRepository(Clock clock) {
        this.clock = clock;
    }

    @Override
    public Counts overview(Period period, Role role) {
        boolean manager = role == Role.MANAGER;
        var values = manager ? managerValues(period) : employeeValues(period);
        LocalDate today = LocalDate.now(clock);
        var cases = values.cases();
        var breakdown = values.breakdown();
        return new Counts(values.notices(), values.matches(), values.open(), values.avgDays(),
                values.previousNotices(), values.previousMatches(), values.previousOpen(),
                values.previousAvgDays(), cases.assigned(), cases.closed(), cases.deathConfirmed(),
                cases.previousAssigned(), cases.previousClosed(), cases.previousDeathConfirmed(),
                series(values, today, period.days()), breakdown,
                new Funnel(values.matches(), values.matches() - breakdown.notReviewedYet(),
                        breakdown.transferred() + breakdown.deathConfirmed(), breakdown.transferred()),
                values.previousFunnel(), today, true,
                manager ? new SourceIssue("Legacy.com", today.minusDays(1)) : null);
    }

    private static MockValues employeeValues(Period period) {
        return switch (period) {
            case SEVEN_DAYS -> new MockValues(42, 9, 4, 3.6, 36, 7, 3, 4.1, 7, 1,
                    new CaseValues(8, 6, 5, 7, 5, 4), new MatchBreakdown(4, 1, 3, 0, 1),
                    new Funnel(7, 6, 4, 3));
            case THIRTY_DAYS -> new MockValues(186, 38, 15, 3.8, 172, 31, 12, 4.2, 15, 2,
                    new CaseValues(31, 27, 18, 27, 24, 16), new MatchBreakdown(16, 2, 15, 3, 2),
                    new Funnel(31, 29, 16, 14));
            case NINETY_DAYS -> new MockValues(540, 112, 27, 3.9, 512, 101, 25, 4.2, 13, 7,
                    new CaseValues(92, 81, 57, 83, 74, 50), new MatchBreakdown(48, 9, 42, 8, 5),
                    new Funnel(101, 96, 50, 42));
        };
    }

    private static MockValues managerValues(Period period) {
        return switch (period) {
            case SEVEN_DAYS -> new MockValues(300, 51, 8, 4.0, 277, 46, 7, 4.5, 7, 1,
                    new CaseValues(0, 0, 23, 0, 0, 20), new MatchBreakdown(20, 3, 15, 8, 5),
                    new Funnel(46, 41, 20, 18));
            case THIRTY_DAYS -> new MockValues(1284, 212, 27, 4.2, 1187, 189, 25, 4.8, 15, 2,
                    new CaseValues(0, 0, 94, 0, 0, 88), new MatchBreakdown(86, 8, 60, 34, 24),
                    new Funnel(189, 166, 88, 80));
            case NINETY_DAYS -> new MockValues(3600, 600, 72, 4.1, 3380, 550, 68, 4.6, 13, 7,
                    new CaseValues(0, 0, 267, 0, 0, 245), new MatchBreakdown(250, 17, 180, 90, 63),
                    new Funnel(550, 492, 245, 230));
        };
    }

    private static List<Point> series(MockValues values, LocalDate today, int periodDays) {
        var points = new ArrayList<Point>();
        LocalDate periodStart = today.minusDays(periodDays - 1L);
        int[] offsets = {0, 3, 1, 5, 2};
        long[] totals = {values.notices(), values.matches(), values.cases().assigned(),
                values.cases().closed(), values.cases().deathConfirmed()};
        long[] weightTotals = new long[offsets.length];
        for (int index = 0; index < values.points(); index++) {
            LocalDate date = pointDate(values, today, index);
            LocalDate startDate = pointStart(values, periodStart, date);
            for (int metric = 0; metric < offsets.length; metric++) {
                weightTotals[metric] += weight(startDate, date, index, offsets[metric]);
            }
        }

        long[] weightsSoFar = new long[offsets.length];
        long[] valuesSoFar = new long[offsets.length];
        for (int index = 0; index < values.points(); index++) {
            LocalDate date = pointDate(values, today, index);
            LocalDate startDate = pointStart(values, periodStart, date);
            long[] pointValues = new long[offsets.length];
            for (int metric = 0; metric < offsets.length; metric++) {
                weightsSoFar[metric] += weight(startDate, date, index, offsets[metric]);
                long next = weightsSoFar[metric] * totals[metric] / weightTotals[metric];
                pointValues[metric] = next - valuesSoFar[metric];
                valuesSoFar[metric] = next;
            }
            points.add(new Point(startDate, date, pointValues[0], pointValues[1], pointValues[2],
                    pointValues[3], pointValues[4]));
        }
        return List.copyOf(points);
    }

    private static LocalDate pointDate(MockValues values, LocalDate today, int index) {
        return today.minusDays((long) (values.points() - index - 1) * values.stepDays());
    }

    private static LocalDate pointStart(MockValues values, LocalDate periodStart, LocalDate endDate) {
        LocalDate start = endDate.minusDays(values.stepDays() - 1L);
        return start.isBefore(periodStart) ? periodStart : start;
    }

    private static int weight(LocalDate startDate, LocalDate endDate, int index, int waveOffset) {
        int weekdays = 0;
        int days = 0;
        for (LocalDate date = startDate; !date.isAfter(endDate); date = date.plusDays(1)) {
            weekdays += WEEKDAY_WEIGHTS[date.getDayOfWeek().getValue() - 1];
            days++;
        }
        return weekdays / days + WAVE[(index + waveOffset) % WAVE.length];
    }

    private record MockValues(long notices, long matches, long open, double avgDays,
                              long previousNotices, long previousMatches, long previousOpen,
                              double previousAvgDays, int points, int stepDays,
                              CaseValues cases, MatchBreakdown breakdown, Funnel previousFunnel) {
    }

    private record CaseValues(long assigned, long closed, long deathConfirmed,
                              long previousAssigned, long previousClosed, long previousDeathConfirmed) {
    }
}
