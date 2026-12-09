package com.notify.statistics;

import java.util.List;
import com.notify.security.Role;
import org.springframework.stereotype.Repository;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

@Repository
@ConditionalOnProperty(name = "notify.statistics.source", havingValue = "empty")
class EmptyStatisticsRepository implements StatisticsRepository {
    @Override
    public Counts overview(Period period, Role role) {
        // TODO E02/E03: count obituary_record, potential_match, and review_record once those tickets create them.
        return new Counts(0, 0, 0, null, null, null, null, null,
                0, 0, 0, null, null, null, List.of(),
                new MatchBreakdown(0, 0, 0, 0, 0), new Funnel(0, 0, 0, 0), null,
                null, false, null);
    }
}
