package com.notify.statistics;

import java.time.LocalDate;
import java.util.List;

public interface StatisticsRepository {
    Counts overview(Period period);

    record Counts(long collectedNotices, long candidateMatches, long openInvestigations,
                  Double avgDaysToClose, Long previousCollectedNotices, Long previousCandidateMatches,
                  Long previousOpenInvestigations, Double previousAvgDaysToClose,
                  List<Point> series, LocalDate lastUpdated, boolean sample) {
    }

    record Point(LocalDate date, long notices, long matches) {
    }
}
