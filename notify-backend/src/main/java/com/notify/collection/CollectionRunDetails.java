package com.notify.collection;

import java.time.LocalDate;
import java.util.List;

import com.notify.notice.ObituaryNotice;

/** NTF-48: one run, what each source gave, and the notices it collected. */
public record CollectionRunDetails(CollectionScheduleResponse.Run run, List<SourceResult> sources,
                                   List<CollectedNoticeSummary> notices) {

    public record SourceResult(long sourceId, String sourceName, int noticesCollected, String error) {
    }

    public record CollectedNoticeSummary(long id, String fullName, Integer birthYear, LocalDate deathDate,
                                         String city, String newspaper) {

        static CollectedNoticeSummary from(ObituaryNotice notice) {
            return new CollectedNoticeSummary(notice.getId(), notice.getFullName(), notice.getBirthYear(),
                    notice.getDeathDate(), notice.getCity(), notice.getNewspaper());
        }
    }
}
