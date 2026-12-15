package com.notify.collection;

import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** The collection schedule (null until an employee saves one) and the most recent runs. */
public record CollectionScheduleResponse(Schedule schedule, String timezone, long activeSources,
                                         List<Run> recentRuns) {

    private static final DateTimeFormatter HOURS_MINUTES = DateTimeFormatter.ofPattern("HH:mm");

    public record Schedule(String runTime, Instant nextRunAt, String savedBy, Instant savedAt) {
    }

    public record Run(long id, Instant startedAt, Instant endedAt, Long durationSeconds, int noticesCollected,
                      int errors, CollectionRunStatus status) {

        static Run from(CollectionRun run) {
            Long duration = run.getEndedAt() == null ? null
                    : Duration.between(run.getStartedAt(), run.getEndedAt()).toSeconds();
            return new Run(run.getId(), run.getStartedAt(), run.getEndedAt(), duration, run.getNoticesCollected(),
                    run.getSourcesFailed(), run.getStatus());
        }
    }

    static CollectionScheduleResponse of(CollectionScheduleService service, CollectionScheduler scheduler) {
        Schedule schedule = service.current()
                .map(saved -> new Schedule(saved.getRunTime().format(HOURS_MINUTES),
                        scheduler.nextRunAt(saved.getRunTime()), saved.getSavedBy(), saved.getSavedAt()))
                .orElse(null);
        return new CollectionScheduleResponse(schedule, scheduler.zone().getId(), service.activeSources(),
                service.recentRuns().stream().map(Run::from).toList());
    }
}
