package com.notify.statistics;

import org.springframework.stereotype.Repository;

@Repository
class EmptyStatisticsRepository implements StatisticsRepository {
    @Override
    public Counts overview(Period period) {
        // TODO E02/E03: count obituary_record, potential_match, and review_record once those tickets create them.
        return new Counts(0, 0, 0, null);
    }
}
