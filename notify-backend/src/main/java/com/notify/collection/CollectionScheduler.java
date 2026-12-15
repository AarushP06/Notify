package com.notify.collection;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.concurrent.ScheduledFuture;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.scheduling.support.CronTrigger;
import org.springframework.stereotype.Component;

/**
 * NTF-48: starts a collection run every day at the saved time (in notify.timezone). Saving a new
 * time replaces the previous trigger, so future runs use it at once.
 */
@Component
public class CollectionScheduler {

    private static final Logger log = LoggerFactory.getLogger(CollectionScheduler.class);

    private final TaskScheduler taskScheduler;
    private final NoticeCollector collector;
    private final CollectionScheduleRepository schedules;
    private final ZoneId zone;
    private final boolean enabled;
    private final Clock clock;
    private ScheduledFuture<?> scheduled;

    public CollectionScheduler(@Qualifier("collectionTaskScheduler") TaskScheduler taskScheduler,
                               NoticeCollector collector, CollectionScheduleRepository schedules,
                               @Value("${notify.timezone:America/Toronto}") String timezone,
                               @Value("${notify.collection.scheduler-enabled:true}") boolean enabled,
                               Clock clock) {
        this.taskScheduler = taskScheduler;
        this.collector = collector;
        this.schedules = schedules;
        this.zone = ZoneId.of(timezone);
        this.enabled = enabled;
        this.clock = clock;
    }

    /**
     * After a restart: runs cut off by the restart are marked FAILED, and the saved schedule keeps
     * triggering runs.
     */
    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        collector.failInterruptedRuns();
        schedules.findById(CollectionSchedule.ID).ifPresent(schedule -> schedule(schedule.getRunTime()));
    }

    public synchronized void schedule(LocalTime runTime) {
        if (scheduled != null) {
            scheduled.cancel(false);
            scheduled = null;
        }
        if (!enabled) {
            log.info("Notice collection scheduler is disabled (notify.collection.scheduler-enabled=false)");
            return;
        }
        scheduled = taskScheduler.schedule(this::runCollection, new CronTrigger(cron(runTime), zone));
        log.info("Notice collection scheduled every day at {} ({})", runTime, zone);
    }

    /** NTF-48: starts a run now, in the background, without changing the schedule. */
    public void collectNow() {
        taskScheduler.schedule(this::runCollection, Instant.now(clock));
    }

    /** When the next run starts for this time of day. */
    public Instant nextRunAt(LocalTime runTime) {
        ZonedDateTime next = CronExpression.parse(cron(runTime)).next(ZonedDateTime.now(clock.withZone(zone)));
        return next == null ? null : next.toInstant();
    }

    public ZoneId zone() {
        return zone;
    }

    private void runCollection() {
        try {
            collector.collect();
        } catch (RuntimeException exception) {
            log.error("Scheduled notice collection failed", exception);
        }
    }

    private static String cron(LocalTime runTime) {
        return "0 %d %d * * *".formatted(runTime.getMinute(), runTime.getHour());
    }

    @PreDestroy
    synchronized void stop() {
        if (scheduled != null) {
            scheduled.cancel(false);
        }
    }
}
