package com.notify.collection;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Optional;
import java.util.concurrent.ScheduledFuture;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.Trigger;
import org.springframework.scheduling.support.CronTrigger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** NTF-48 Scenario 2: future runs are triggered automatically at the configured time. */
class CollectionSchedulerTests {

    // Monday, December 14, 2026, 10:00 in Montréal.
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-14T15:00:00Z"), ZoneId.of("UTC"));

    private final TaskScheduler taskScheduler = mock(TaskScheduler.class);
    private final NoticeCollector collector = mock(NoticeCollector.class);
    private final CollectionScheduleRepository schedules = mock(CollectionScheduleRepository.class);

    private CollectionScheduler scheduler(boolean enabled) {
        return new CollectionScheduler(taskScheduler, collector, schedules, "America/Toronto", enabled, CLOCK);
    }

    @Test
    void schedulesARunEveryDayAtTheSavedTimeInMontrealTime() {
        ScheduledFuture<?> future = mock(ScheduledFuture.class);
        doReturn(future).when(taskScheduler).schedule(any(Runnable.class), any(Trigger.class));

        scheduler(true).schedule(LocalTime.of(6, 30));

        var trigger = ArgumentCaptor.forClass(Trigger.class);
        verify(taskScheduler).schedule(any(Runnable.class), trigger.capture());
        assertThat(trigger.getValue()).isInstanceOf(CronTrigger.class);
        assertThat(((CronTrigger) trigger.getValue()).getExpression()).isEqualTo("0 30 6 * * *");
    }

    @Test
    void theScheduledTaskRunsACollection() {
        doReturn(mock(ScheduledFuture.class)).when(taskScheduler).schedule(any(Runnable.class), any(Trigger.class));
        scheduler(true).schedule(LocalTime.of(6, 0));

        var task = ArgumentCaptor.forClass(Runnable.class);
        verify(taskScheduler).schedule(task.capture(), any(Trigger.class));
        task.getValue().run();

        verify(collector).collect();
    }

    @Test
    void aNewTimeReplacesThePreviousOne() {
        ScheduledFuture<?> first = mock(ScheduledFuture.class);
        ScheduledFuture<?> second = mock(ScheduledFuture.class);
        doReturn(first, second).when(taskScheduler).schedule(any(Runnable.class), any(Trigger.class));
        var scheduler = scheduler(true);

        scheduler.schedule(LocalTime.of(6, 0));
        scheduler.schedule(LocalTime.of(22, 15));

        verify(first).cancel(false);
        verify(second, never()).cancel(false);
    }

    @Test
    void theSavedScheduleIsRestoredWhenTheApplicationStarts() {
        when(schedules.findById(CollectionSchedule.ID))
                .thenReturn(Optional.of(new CollectionSchedule(LocalTime.of(5, 45), "Avery Employee", Instant.EPOCH)));
        doReturn(mock(ScheduledFuture.class)).when(taskScheduler).schedule(any(Runnable.class), any(Trigger.class));

        scheduler(true).start();

        verify(collector).failInterruptedRuns();
        var trigger = ArgumentCaptor.forClass(Trigger.class);
        verify(taskScheduler).schedule(any(Runnable.class), trigger.capture());
        assertThat(((CronTrigger) trigger.getValue()).getExpression()).isEqualTo("0 45 5 * * *");
    }

    @Test
    void interruptedRunsAreClearedAtStartupEvenWithoutASchedule() {
        when(schedules.findById(CollectionSchedule.ID)).thenReturn(Optional.empty());

        scheduler(true).start();

        verify(collector).failInterruptedRuns();
        verify(taskScheduler, never()).schedule(any(Runnable.class), any(Trigger.class));
    }

    @Test
    void nothingIsScheduledWhenTheSchedulerIsDisabled() {
        scheduler(false).schedule(LocalTime.of(6, 0));

        verify(taskScheduler, never()).schedule(any(Runnable.class), any(Trigger.class));
    }

    @Test
    void nextRunIsLaterTodayOrTomorrowInMontrealTime() {
        var scheduler = scheduler(true);

        // 10:00 now: 22:15 is later today, 06:00 is tomorrow (Eastern Standard Time, UTC-5).
        assertThat(scheduler.nextRunAt(LocalTime.of(22, 15))).isEqualTo(Instant.parse("2026-12-15T03:15:00Z"));
        assertThat(scheduler.nextRunAt(LocalTime.of(6, 0))).isEqualTo(Instant.parse("2026-12-15T11:00:00Z"));
    }
}
