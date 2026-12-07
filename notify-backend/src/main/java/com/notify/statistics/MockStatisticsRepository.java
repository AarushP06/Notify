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
            case SEVEN_DAYS -> new MockValues(42, 9, 4, 3.6, 36, 7, 3, 4.1, 7, 1);
            case THIRTY_DAYS -> new MockValues(186, 38, 15, 3.8, 172, 31, 12, 4.3, 15, 2);
            case NINETY_DAYS -> new MockValues(540, 112, 27, 3.9, 512, 101, 25, 4.2, 13, 7);
        };
        LocalDate today = LocalDate.now(clock);
        return new Counts(values.notices(), values.matches(), values.open(), values.avgDays(),
                values.previousNotices(), values.previousMatches(), values.previousOpen(),
                values.previousAvgDays(), series(values, today), today, true);
    }

    private static List<Point> series(MockValues values, LocalDate today) {
        var points = new ArrayList<Point>();
        long totalWeight = 0;
        long matchWeight = 0;
        for (int index = 0; index < values.points(); index++) {
            LocalDate date = pointDate(values, today, index);
            totalWeight += weight(date, values.stepDays(), index, 0);
            matchWeight += weight(date, values.stepDays(), index, 3);
        }

        long noticesSoFar = 0;
        long matchesSoFar = 0;
        long noticeWeightsSoFar = 0;
        long matchWeightsSoFar = 0;
        for (int index = 0; index < values.points(); index++) {
            LocalDate date = pointDate(values, today, index);
            noticeWeightsSoFar += weight(date, values.stepDays(), index, 0);
            matchWeightsSoFar += weight(date, values.stepDays(), index, 3);
            long nextNotices = noticeWeightsSoFar * values.notices() / totalWeight;
            long nextMatches = matchWeightsSoFar * values.matches() / matchWeight;
            points.add(new Point(date, nextNotices - noticesSoFar, nextMatches - matchesSoFar));
            noticesSoFar = nextNotices;
            matchesSoFar = nextMatches;
        }
        return List.copyOf(points);
    }

    private static LocalDate pointDate(MockValues values, LocalDate today, int index) {
        return today.minusDays((long) (values.points() - index - 1) * values.stepDays());
    }

    private static int weight(LocalDate date, int stepDays, int index, int waveOffset) {
        int weekdays = 0;
        for (int day = 0; day < stepDays; day++) {
            weekdays += WEEKDAY_WEIGHTS[date.minusDays(day).getDayOfWeek().getValue() - 1];
        }
        return weekdays / stepDays + WAVE[(index + waveOffset) % WAVE.length];
    }

    private record MockValues(long notices, long matches, long open, double avgDays,
                              long previousNotices, long previousMatches, long previousOpen,
                              double previousAvgDays, int points, int stepDays) {
    }
}
