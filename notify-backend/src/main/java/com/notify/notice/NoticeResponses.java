package com.notify.notice;

import java.time.LocalDate;
import java.util.List;

/** NTF-44: what the public notice endpoints return. */
public final class NoticeResponses {

    static final int EXCERPT_LENGTH = 220;

    private NoticeResponses() {
    }

    /** One search result: name, dates, place and source, with a short excerpt. */
    public record NoticeSummary(long id, String fullName, Integer birthYear, LocalDate deathDate, String city,
                         String newspaper, LocalDate publishedOn, String excerpt) {

        static NoticeSummary from(ObituaryNotice notice) {
            return new NoticeSummary(notice.getId(), notice.getFullName(), notice.getBirthYear(),
                    notice.getDeathDate(), notice.getCity(), notice.getNewspaper(), notice.getPublishedOn(),
                    NoticeResponses.excerpt(notice.getNoticeText()));
        }
    }

    public record NoticeSearchResponse(String name, int total, List<NoticeSummary> notices) {
    }

    /** The full notice. */
    public record NoticeDetails(long id, String fullName, Integer birthYear, LocalDate deathDate, String city,
                         String newspaper, LocalDate publishedOn, String noticeText, String sourceUrl) {

        static NoticeDetails from(ObituaryNotice notice) {
            return new NoticeDetails(notice.getId(), notice.getFullName(), notice.getBirthYear(),
                    notice.getDeathDate(), notice.getCity(), notice.getNewspaper(), notice.getPublishedOn(),
                    notice.getNoticeText(), notice.getSourceUrl());
        }
    }

    /** The start of the notice, cut at a word, with "…" when shortened. */
    static String excerpt(String text) {
        String flat = text.strip().replaceAll("\\s+", " ");
        if (flat.length() <= EXCERPT_LENGTH) {
            return flat;
        }
        int cut = flat.lastIndexOf(' ', EXCERPT_LENGTH);
        return flat.substring(0, cut > 0 ? cut : EXCERPT_LENGTH).replaceAll("[\\s,;:.]+$", "") + "…";
    }
}
