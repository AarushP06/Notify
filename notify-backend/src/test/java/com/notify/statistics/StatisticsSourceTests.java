package com.notify.statistics;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import com.notify.security.Role;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class StatisticsSourceTests {
    @Test
    void workloadCountsAreStableByEmployeeAndEmptySourceIsZero() {
        var id = UUID.fromString("00000000-0000-0000-0000-000000000011");
        var anotherId = UUID.fromString("00000000-0000-0000-0000-000000000012");
        contextRunner.run(context -> {
            var source = context.getBean(StatisticsRepository.class);
            var metrics = source.workloadByEmployee(List.of(id, anotherId));
            assertThat(metrics).containsOnlyKeys(id, anotherId);
            assertThat(metrics).isEqualTo(source.workloadByEmployee(List.of(id, anotherId)));
            assertThat(metrics.get(id).openInvestigations()).isBetween(1L, 9L);
            assertThat(metrics.get(id).transfers()).isBetween(0L, 2L);
            assertThat(metrics.get(id).avgDays()).isBetween(3.0, 5.9);
            assertThat(source.workloadTotals()).isEqualTo(new StatisticsRepository.WorkloadTotals(
                    2, 3, 3, 8, 6, List.of(
                    new StatisticsRepository.TransferStatusCount(
                            StatisticsRepository.TransferStatus.WAITING_FOR_APPROVAL, 2),
                    new StatisticsRepository.TransferStatusCount(
                            StatisticsRepository.TransferStatus.SENT_TO_POLICY_ADMINISTRATION, 14),
                    new StatisticsRepository.TransferStatusCount(
                            StatisticsRepository.TransferStatus.REJECTED, 1),
                    new StatisticsRepository.TransferStatusCount(
                            StatisticsRepository.TransferStatus.RECALLED, 1))));
            assertThat(source.sample()).isTrue();
        });
        contextRunner.withPropertyValues("notify.statistics.source=empty").run(context -> {
            var source = context.getBean(StatisticsRepository.class);
            assertThat(source.workloadByEmployee(List.of(id, anotherId))).containsOnlyKeys(id, anotherId)
                    .containsValue(new StatisticsRepository.EmployeeMetrics(0, 0, 0));
            assertThat(source.workloadTotals()).isEqualTo(new StatisticsRepository.WorkloadTotals(
                    0, 0, 0, 0, 0, List.of()));
            assertThat(source.sample()).isFalse();
        });
    }

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(StatisticsSourceConfiguration.class,
                    StatisticsTimeConfiguration.class);

    @Test
    void mockIsTheDefaultSourceAndHasFixedTotalsForEachPeriod() {
        contextRunner.run(context -> {
            assertThat(context.getBean(Clock.class).getZone()).isEqualTo(ZoneId.of("America/Toronto"));
            assertThat(context).hasSingleBean(StatisticsRepository.class);
            assertThat(context.getBean(StatisticsRepository.class)).isInstanceOf(MockStatisticsRepository.class);
            var repository = context.getBean(StatisticsRepository.class);
            assertMockPeriod(repository.overview(Period.SEVEN_DAYS, Role.EMPLOYEE), 42, 9, 4, 3.6,
                    36, 7, 3, 4.1, 7, 1);
            assertMockPeriod(repository.overview(Period.THIRTY_DAYS, Role.EMPLOYEE), 186, 38, 15, 3.8,
                    172, 31, 12, 4.2, 15, 2);
            assertMockPeriod(repository.overview(Period.NINETY_DAYS, Role.EMPLOYEE), 540, 112, 27, 3.9,
                    512, 101, 25, 4.2, 13, 7);
            assertThat(repository.overview(Period.THIRTY_DAYS, Role.EMPLOYEE))
                    .isEqualTo(repository.overview(Period.THIRTY_DAYS, Role.EMPLOYEE));
        });
    }

    @Test
    void torontoDateDoesNotRollOverAtUtcMidnight() {
        var instant = Instant.parse("2026-12-07T00:30:00Z");
        contextRunner.withBean(Clock.class, () -> Clock.fixed(instant, ZoneId.of("America/Toronto")))
                .run(context -> {
                    var counts = context.getBean(StatisticsRepository.class).overview(Period.SEVEN_DAYS, Role.EMPLOYEE);
                    assertThat(counts.lastUpdated()).isEqualTo(LocalDate.of(2026, 12, 6));
                    assertThat(counts.series().getLast().date()).isEqualTo(LocalDate.of(2026, 12, 6));
                });
    }

    @Test
    void managerMockUsesTeamTotalsAndConsistentBreakdownForEveryPeriod() {
        contextRunner.run(context -> {
            var repository = context.getBean(StatisticsRepository.class);
            long[][] expected = {{300, 51, 23}, {1284, 212, 94}, {3600, 600, 267}};
            int index = 0;
            for (Period period : Period.values()) {
                var counts = repository.overview(period, Role.MANAGER);
                assertThat(counts.collectedNotices()).isEqualTo(expected[index][0]);
                assertThat(counts.candidateMatches()).isEqualTo(expected[index][1]);
                assertThat(counts.deathConfirmed()).isEqualTo(expected[index][2]);
                assertThat(counts.series().stream().mapToLong(StatisticsRepository.Point::notices).sum())
                        .isEqualTo(counts.collectedNotices());
                assertThat(counts.series().stream().mapToLong(StatisticsRepository.Point::matches).sum())
                        .isEqualTo(counts.candidateMatches());
                assertThat(counts.series().stream().mapToLong(StatisticsRepository.Point::confirmed).sum())
                        .isEqualTo(counts.deathConfirmed());
                var breakdown = counts.matchBreakdown();
                assertThat(breakdown.transferred() + breakdown.deathConfirmed() + breakdown.underReview()
                        + breakdown.falsePositive() + breakdown.notReviewedYet())
                        .isEqualTo(counts.candidateMatches());
                assertThat(counts.funnel().matchesAssigned()).isEqualTo(counts.candidateMatches());
                assertThat(counts.funnel().reviewed())
                        .isEqualTo(counts.candidateMatches() - breakdown.notReviewedYet());
                assertThat(counts.funnel().deathConfirmed()).isEqualTo(counts.deathConfirmed());
                assertThat(counts.funnel().transferred()).isEqualTo(breakdown.transferred());
                assertThat(counts.sourceIssue().source()).isEqualTo("Legacy.com");
                assertThat(counts.sourceIssue().date()).isEqualTo(counts.lastUpdated().minusDays(1));
                assertThat(counts).isEqualTo(repository.overview(period, Role.MANAGER));
                index++;
            }
            var thirtyDays = repository.overview(Period.THIRTY_DAYS, Role.MANAGER);
            assertThat(thirtyDays.avgDaysToClose()).isEqualTo(4.2);
            assertThat(thirtyDays.matchBreakdown())
                    .isEqualTo(new StatisticsRepository.MatchBreakdown(86, 8, 60, 34, 24));
        });
    }

    @Test
    void emptySourceHasNoDataAndIsNotSample() {
        contextRunner.withPropertyValues("notify.statistics.source=empty").run(context -> {
            assertThat(context).hasSingleBean(StatisticsRepository.class);
            assertThat(context.getBean(StatisticsRepository.class)).isInstanceOf(EmptyStatisticsRepository.class);
            for (Period period : Period.values()) {
                assertThat(context.getBean(StatisticsRepository.class).overview(period, Role.MANAGER))
                        .isEqualTo(new StatisticsRepository.Counts(0, 0, 0, null,
                                null, null, null, null, 0, 0, 0, null, null, null,
                                List.of(), new StatisticsRepository.MatchBreakdown(0, 0, 0, 0, 0),
                                new StatisticsRepository.Funnel(0, 0, 0, 0), null, null, false, null));
            }
        });
    }

    @Test
    void invalidSourceFailsStartupWithAllowedValues() {
        contextRunner.withPropertyValues("notify.statistics.source=unknown").run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure())
                    .hasRootCauseMessage("notify.statistics.source must be mock or empty (was: unknown)");
        });
    }

    private static void assertMockPeriod(StatisticsRepository.Counts counts, long notices, long matches,
                                         long open, double avgDays, long previousNotices, long previousMatches,
                                         long previousOpen, double previousAvgDays, int points, int stepDays) {
        assertThat(counts.collectedNotices()).isEqualTo(notices);
        assertThat(counts.candidateMatches()).isEqualTo(matches);
        assertThat(counts.openInvestigations()).isEqualTo(open);
        assertThat(counts.avgDaysToClose()).isEqualTo(avgDays);
        assertThat(counts.previousCollectedNotices()).isEqualTo(previousNotices);
        assertThat(counts.previousCandidateMatches()).isEqualTo(previousMatches);
        assertThat(counts.previousOpenInvestigations()).isEqualTo(previousOpen);
        assertThat(counts.previousAvgDaysToClose()).isEqualTo(previousAvgDays);
        assertThat(counts.lastUpdated()).isEqualTo(LocalDate.now(ZoneId.of("America/Toronto")));
        assertThat(counts.sample()).isTrue();
        assertThat(counts.series()).hasSize(points);
        assertThat(counts.series()).extracting(StatisticsRepository.Point::date)
                .isSorted().doesNotHaveDuplicates();
        assertThat(counts.series().getLast().date()).isEqualTo(counts.lastUpdated());
        int periodDays = points == 7 ? 7 : points == 15 ? 30 : 90;
        assertThat(counts.series().getFirst().startDate())
                .isEqualTo(counts.lastUpdated().minusDays(periodDays - 1L));
        assertThat(counts.series().stream().mapToLong(point ->
                ChronoUnit.DAYS.between(point.startDate(), point.date()) + 1).sum())
                .isEqualTo(periodDays);
        for (int index = 1; index < points; index++) {
            assertThat(ChronoUnit.DAYS.between(counts.series().get(index - 1).date(),
                    counts.series().get(index).date())).isEqualTo(stepDays);
            assertThat(counts.series().get(index).startDate())
                    .isEqualTo(counts.series().get(index - 1).date().plusDays(1));
        }
        assertThat(counts.series().stream().mapToLong(StatisticsRepository.Point::notices).sum()).isEqualTo(notices);
        assertThat(counts.series().stream().mapToLong(StatisticsRepository.Point::matches).sum()).isEqualTo(matches);
        assertThat(counts.series().stream().mapToLong(StatisticsRepository.Point::assigned).sum())
                .isEqualTo(counts.casesAssigned());
        assertThat(counts.series().stream().mapToLong(StatisticsRepository.Point::closed).sum())
                .isEqualTo(counts.casesClosed());
        assertThat(counts.series().stream().mapToLong(StatisticsRepository.Point::confirmed).sum())
                .isEqualTo(counts.deathConfirmed());
        var breakdown = counts.matchBreakdown();
        var funnel = counts.funnel();
        assertThat(breakdown.transferred() + breakdown.deathConfirmed() + breakdown.underReview()
                + breakdown.falsePositive() + breakdown.notReviewedYet()).isEqualTo(matches);
        assertThat(funnel.matchesAssigned()).isEqualTo(matches);
        assertThat(funnel.reviewed()).isEqualTo(matches - breakdown.notReviewedYet());
        assertThat(funnel.deathConfirmed()).isEqualTo(breakdown.transferred() + breakdown.deathConfirmed());
        assertThat(funnel.deathConfirmed()).isEqualTo(counts.deathConfirmed());
        assertThat(funnel.transferred()).isEqualTo(breakdown.transferred());
        assertThat(counts.previousFunnel().matchesAssigned()).isEqualTo(previousMatches);
        assertThat(counts.series().stream().map(StatisticsRepository.Point::notices).distinct().count())
                .isGreaterThan(2);
    }
}
