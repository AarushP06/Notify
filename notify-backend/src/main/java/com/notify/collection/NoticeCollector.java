package com.notify.collection;

import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import com.notify.notice.ObituaryNotice;
import com.notify.notice.ObituaryNoticeRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * NTF-48: one collection run. Collects new notices from each active source and records the run
 * with its start time, end time and number of notices. A source that fails does not stop the others.
 */
@Service
public class NoticeCollector {

    private static final Logger log = LoggerFactory.getLogger(NoticeCollector.class);

    private final ObituarySourceRepository sources;
    private final CollectionRunRepository runs;
    private final CollectionRunSourceRepository runSources;
    private final ObituaryNoticeRepository notices;
    private final NoticeFeed feed;
    private final TransactionTemplate transaction;
    private final Clock clock;
    private final AtomicBoolean running = new AtomicBoolean();

    public NoticeCollector(ObituarySourceRepository sources, CollectionRunRepository runs,
                           CollectionRunSourceRepository runSources, ObituaryNoticeRepository notices,
                           NoticeFeed feed, TransactionTemplate transaction, Clock clock) {
        this.sources = sources;
        this.runs = runs;
        this.runSources = runSources;
        this.notices = notices;
        this.feed = feed;
        this.transaction = transaction;
        this.clock = clock;
    }

    /** Runs a collection, or returns empty when one is already running. */
    public Optional<CollectionRun> collect() {
        if (!running.compareAndSet(false, true)) {
            log.warn("Notice collection skipped: the previous run is still running");
            return Optional.empty();
        }
        try {
            return Optional.of(run());
        } finally {
            running.set(false);
        }
    }

    /**
     * At startup no run can be in progress yet, so a run still marked RUNNING was cut off by a crash
     * or redeploy. Marks each one FAILED with an end time, so "Collect now" is not blocked forever.
     * Returns how many were marked.
     */
    public int failInterruptedRuns() {
        List<CollectionRun> interrupted = runs.findByStatus(CollectionRunStatus.RUNNING);
        Instant now = clock.instant();
        interrupted.forEach(run -> run.interrupt(now));
        runs.saveAll(interrupted);
        if (!interrupted.isEmpty()) {
            log.warn("{} collection run(s) were interrupted by a restart and are now marked FAILED",
                    interrupted.size());
        }
        return interrupted.size();
    }

    private CollectionRun run() {
        CollectionRun run = runs.save(new CollectionRun(clock.instant()));
        int collected = 0;
        int succeeded = 0;
        int failed = 0;
        try {
            for (ObituarySource source : sources.findByActiveTrueOrderByNameAscIdAsc()) {
                Instant started = clock.instant();
                try {
                    int stored = store(run.getId(), source, feed.fetch(source));
                    runSources.save(new CollectionRunSource(run.getId(), source.getId(), started, clock.instant(),
                            stored, null));
                    collected += stored;
                    succeeded++;
                } catch (RuntimeException exception) {
                    log.warn("Notice collection from source {} ({}) failed", source.getId(), source.getName(),
                            exception);
                    runSources.save(new CollectionRunSource(run.getId(), source.getId(), started, clock.instant(),
                            0, errorMessage(exception)));
                    failed++;
                }
            }
        } catch (RuntimeException exception) {
            // The sources could not be listed or a result could not be recorded: end the run as failed.
            log.error("Notice collection run {} stopped", run.getId(), exception);
            failed = Math.max(failed, 1);
            run.finish(clock.instant(), collected, succeeded, failed);
            runs.save(run);
            throw exception;
        }
        run.finish(clock.instant(), collected, succeeded, failed);
        run = runs.save(run);
        log.info("Notice collection run {} ended: {} new notices, {} sources failed", run.getId(), collected, failed);
        return run;
    }

    /** Stores the notices not collected before, all or none, and returns how many were new. */
    private int store(Long runId, ObituarySource source, List<CollectedNotice> found) {
        Integer stored = transaction.execute(status -> {
            Instant collectedAt = clock.instant();
            Set<String> seen = new HashSet<>();
            int count = 0;
            for (CollectedNotice notice : found) {
                if (notice == null || !notice.isValid()) {
                    continue;
                }
                String url = notice.url().strip();
                if (!seen.add(url) || notices.existsBySourceUrl(url)) {
                    continue;
                }
                notices.save(new ObituaryNotice(notice.fullName().strip(), notice.birthYear(), notice.deathDate(),
                        notice.city() == null || notice.city().isBlank() ? null : notice.city().strip(),
                        source.getName(), notice.publishedOn(), notice.noticeText().strip(), url, collectedAt,
                        source.getId(), runId));
                count++;
            }
            return count;
        });
        return stored == null ? 0 : stored;
    }

    private static String errorMessage(RuntimeException exception) {
        String message = exception instanceof NoticeFeedException ? exception.getMessage()
                : "The source's notices could not be saved.";
        return message.length() > CollectionRunSource.MAX_ERROR_LENGTH
                ? message.substring(0, CollectionRunSource.MAX_ERROR_LENGTH) : message;
    }
}
