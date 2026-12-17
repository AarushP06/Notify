package com.notify.notice;

import java.time.Clock;
import com.notify.report.RecordedNotice;
import com.notify.report.RecordedSearch;
import com.notify.report.RecordedSearchRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Records the existing index query, not a live search of every notice publisher. */
@Service
public class StaffNoticeSearchService {
    private final NoticeSearchService search;
    private final RecordedSearchRepository history;
    private final Clock clock;

    public StaffNoticeSearchService(NoticeSearchService search, RecordedSearchRepository history, Clock clock) {
        this.search = search;
        this.history = history;
        this.clock = clock;
    }

    @Transactional
    public NoticeSearchService.Result search(String name, String subject) {
        var result = search.search(name);
        history.save(new RecordedSearch(subject, clock.instant(), "Collected obituary notice index", result.total(),
                result.notices().stream().map(n -> new RecordedNotice(n.getId(), n.getFullName(),
                        n.getNewspaper(), n.getPublishedOn())).toList()));
        return result;
    }
}
