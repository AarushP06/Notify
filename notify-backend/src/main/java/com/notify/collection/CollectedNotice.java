package com.notify.collection;

import java.time.LocalDate;

/**
 * NTF-48: one notice as a source's feed gives it. {@code url} is the notice's own HTTPS address and
 * identifies it, so a notice seen again in a later run is not stored twice.
 */
public record CollectedNotice(String fullName, Integer birthYear, LocalDate deathDate, String city,
                              LocalDate publishedOn, String noticeText, String url) {

    /** Same limits as the obituary_notice table, so a bad notice is skipped instead of failing the source. */
    boolean isValid() {
        return hasText(fullName, 200)
                && (birthYear == null || (birthYear >= 1850 && birthYear <= 2100))
                && deathDate != null
                && (city == null || city.strip().length() <= 120)
                && publishedOn != null
                && hasText(noticeText, 20000)
                && hasText(url, 500) && url.strip().startsWith("https://");
    }

    private static boolean hasText(String value, int maxLength) {
        return value != null && !value.isBlank() && value.strip().length() <= maxLength;
    }
}
