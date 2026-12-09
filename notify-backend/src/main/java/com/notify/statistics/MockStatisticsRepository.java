package com.notify.statistics;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;

@Repository
@ConditionalOnProperty(name = "notify.statistics.source", havingValue = "mock", matchIfMissing = true)
class MockStatisticsRepository implements StatisticsRepository {
    private static final int[] WEEKDAY_WEIGHTS = {95, 110, 125, 120, 100, 55, 45};
    private static final int[] WAVE = {0, 12, -9, 7, -5, 11, -7, 4};
    private final Clock clock;

    MockStatisticsRepository(Clock clock) {
        this.clock = clock;
    }

    @Override
    public Counts overview(Period period) {
        var values = switch (period) {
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
                values.previousFunnel(), today, true);
    }

    private static List<Point> series(MockValues values, LocalDate today, int periodDays) {
        var points = new ArrayList<Point>();
        LocalDate periodStart = today.minusDays(periodDays - 1L);
        int[] offsets = {0, 3, 1, 5};
        long[] totals = {values.notices(), values.matches(), values.cases().assigned(),
                values.cases().closed()};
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
            points.add(new Point(startDate, date, pointValues[0], pointValues[1], pointValues[2], pointValues[3]));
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
