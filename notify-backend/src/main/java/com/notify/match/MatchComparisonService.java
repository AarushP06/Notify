package com.notify.match;

import java.time.LocalDate;
import java.time.Period;
import java.util.List;
import com.notify.notice.NoticeSearchService;
import com.notify.notice.ObituaryNotice;
import org.springframework.stereotype.Service;

/** Structured comparisons for the five rows of the Assess match page. */
@Service
public class MatchComparisonService {
    public enum Result { AGREES, DIFFERS, NEEDS_REVIEW, NO_INFORMATION }
    public enum Field { FULL_NAME, DATE_OF_BIRTH, CITY, SPOUSE, DATE_OF_DEATH }
    public record ComparedField(Field field, String clientValue, String noticeValue, Result result, String hint) { }

    public static final String SPOUSE_HINT =
            "a married surname and a birth surname can refer to the same person";

    public List<ComparedField> compare(ClientRecord client, ObituaryNotice notice) {
        return List.of(name(client, notice), birthDate(client, notice), city(client, notice),
                spouse(client, notice), deathDate(client, notice));
    }

    ComparedField name(ClientRecord client, ObituaryNotice notice) {
        return new ComparedField(Field.FULL_NAME, client.getFullName(), notice.getFullName(),
                equalNormalized(client.getFullName(), notice.getFullName()) ? Result.AGREES : Result.DIFFERS, null);
    }

    ComparedField birthDate(ClientRecord client, ObituaryNotice notice) {
        LocalDate fullDate = notice.getBirthDate();
        Integer year = fullDate == null ? notice.getBirthYear() : Integer.valueOf(fullDate.getYear());
        String noticeValue = fullDate == null ? year == null ? null : year.toString()
                : fullDate + " (age " + Period.between(fullDate, notice.getDeathDate()).getYears() + ")";
        Result result;
        if (fullDate != null) {
            result = fullDate.equals(client.getBirthDate()) ? Result.AGREES : Result.DIFFERS;
        } else if (year != null) {
            result = year == client.getBirthDate().getYear() ? Result.AGREES : Result.DIFFERS;
        } else {
            result = Result.NO_INFORMATION;
        }
        return new ComparedField(Field.DATE_OF_BIRTH, client.getBirthDate().toString(), noticeValue, result, null);
    }

    ComparedField city(ClientRecord client, ObituaryNotice notice) {
        return new ComparedField(Field.CITY, client.getCity(), notice.getCity(),
                missing(notice.getCity()) ? Result.NO_INFORMATION
                        : equalNormalized(client.getCity(), notice.getCity()) ? Result.AGREES : Result.DIFFERS, null);
    }

    ComparedField spouse(ClientRecord client, ObituaryNotice notice) {
        String left = client.getSpouseName();
        String right = notice.getSpouseName();
        if (missing(left) || missing(right)) {
            return new ComparedField(Field.SPOUSE, left, right, Result.NO_INFORMATION, null);
        }
        if (equalNormalized(left, right)) {
            return new ComparedField(Field.SPOUSE, left, right, Result.AGREES, null);
        }
        String[] leftWords = NoticeSearchService.normalize(left).split(" ");
        String[] rightWords = NoticeSearchService.normalize(right).split(" ");
        if (leftWords[0].equals(rightWords[0]) && (leftWords.length < 2 || rightWords.length < 2)) {
            return new ComparedField(Field.SPOUSE, left, right, Result.NO_INFORMATION, null);
        }
        if (leftWords[0].equals(rightWords[0])) {
            return new ComparedField(Field.SPOUSE, left, right, Result.NEEDS_REVIEW, SPOUSE_HINT);
        }
        return new ComparedField(Field.SPOUSE, left, right, Result.DIFFERS, null);
    }

    ComparedField deathDate(ClientRecord client, ObituaryNotice notice) {
        LocalDate left = client.getDateOfDeath();
        return new ComparedField(Field.DATE_OF_DEATH, left == null ? "Not on record" : left.toString(),
                notice.getDeathDate().toString(), left == null ? Result.NO_INFORMATION
                        : left.equals(notice.getDeathDate()) ? Result.AGREES : Result.DIFFERS, null);
    }

    private static boolean equalNormalized(String left, String right) {
        return NoticeSearchService.normalize(left).equals(NoticeSearchService.normalize(right));
    }

    private static boolean missing(String value) {
        return value == null || value.isBlank();
    }
}
