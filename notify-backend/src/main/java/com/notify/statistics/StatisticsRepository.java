package com.notify.statistics;

import java.time.LocalDate;

public interface StatisticsRepository {
    Counts overview(Period period);

    record Counts(long collectedNotices, long candidateMatches, long openInvestigations,
                  LocalDate lastUpdated) {
    }
}
