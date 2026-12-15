package com.notify.collection;

import java.time.Clock;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import com.notify.notice.ObituaryNoticeRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class CollectionScheduleService {

    private final CollectionScheduleRepository schedules;
    private final CollectionRunRepository runs;
    private final ObituarySourceRepository sources;
    private final CollectionRunSourceRepository runSources;
    private final ObituaryNoticeRepository notices;
    private final CollectionScheduler scheduler;
    private final Clock clock;

    public CollectionScheduleService(CollectionScheduleRepository schedules, CollectionRunRepository runs,
                                     ObituarySourceRepository sources, CollectionRunSourceRepository runSources,
                                     ObituaryNoticeRepository notices, CollectionScheduler scheduler, Clock clock) {
        this.schedules = schedules;
        this.runs = runs;
        this.sources = sources;
        this.runSources = runSources;
        this.notices = notices;
        this.scheduler = scheduler;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Optional<CollectionSchedule> current() {
        return schedules.findById(CollectionSchedule.ID);
    }

    /** Saves the daily collection time. Future runs use it as soon as the save is committed. */
    @Transactional
    public CollectionSchedule save(LocalTime runTime, String savedBy) {
        CollectionSchedule schedule = schedules.findById(CollectionSchedule.ID)
                .map(existing -> {
                    existing.change(runTime, savedBy, clock.instant());
                    return existing;
                })
                .orElseGet(() -> new CollectionSchedule(runTime, savedBy, clock.instant()));
        CollectionSchedule saved = schedules.saveAndFlush(schedule);
        LocalTime time = saved.getRunTime();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                scheduler.schedule(time);
            }
        });
        return saved;
    }

    @Transactional(readOnly = true)
    public List<CollectionRun> recentRuns() {
        return runs.findTop10ByOrderByStartedAtDescIdDesc();
    }

    /** A run, what each source gave and the notices it collected; empty when there is no such run. */
    @Transactional(readOnly = true)
    public Optional<CollectionRunDetails> runDetails(long runId) {
        return runs.findById(runId).map(run -> {
            var results = runSources.findByRunIdOrderByIdAsc(runId);
            Map<Long, String> names = sources.findAllById(results.stream().map(CollectionRunSource::getSourceId).toList())
                    .stream().collect(Collectors.toMap(ObituarySource::getId, ObituarySource::getName));
            return new CollectionRunDetails(CollectionScheduleResponse.Run.from(run),
                    results.stream().map(result -> new CollectionRunDetails.SourceResult(result.getSourceId(),
                            names.getOrDefault(result.getSourceId(), "Source " + result.getSourceId()),
                            result.getNoticesCollected(), result.getError())).toList(),
                    notices.findTop200ByCollectionRunIdOrderByFullNameAscIdAsc(runId).stream()
                            .map(CollectionRunDetails.CollectedNoticeSummary::from).toList());
        });
    }

    /** Starts a run now unless one is already running; returns whether it was started. */
    @Transactional(readOnly = true)
    public boolean collectNow() {
        if (runs.existsByStatus(CollectionRunStatus.RUNNING)) {
            return false;
        }
        scheduler.collectNow();
        return true;
    }

    @Transactional(readOnly = true)
    public long activeSources() {
        return sources.countByActiveTrue();
    }
}
