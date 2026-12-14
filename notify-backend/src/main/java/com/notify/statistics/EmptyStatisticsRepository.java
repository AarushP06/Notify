package com.notify.statistics;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import com.notify.security.Role;

class EmptyStatisticsRepository implements StatisticsRepository {
    @Override
    public Map<UUID, EmployeeMetrics> workloadByEmployee(List<UUID> employeeIds) {
        return employeeIds.stream().collect(Collectors.toUnmodifiableMap(id -> id,
                id -> new EmployeeMetrics(0, 0, 0)));
    }

    @Override
    public WorkloadTotals workloadTotals() {
        return new WorkloadTotals(0, 0, 0, 0, 0, List.of());
    }

    @Override
    public boolean sample() {
        return false;
    }

    @Override
    public Counts overview(Period period, Role role) {
        // TODO E02/E03: count obituary_record, potential_match, and review_record once those tickets create them.
        return new Counts(0, 0, 0, null, null, null, null, null,
                0, 0, 0, null, null, null, List.of(),
                new MatchBreakdown(0, 0, 0, 0, 0), new Funnel(0, 0, 0, 0), null,
                null, false, null);
    }
}
