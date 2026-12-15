package com.notify.notice;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.transaction.annotation.Transactional;

/** NTF-44: search collected obituary notices by a person's name. */
@Service
public class NoticeSearchService {

    static final int MIN_LETTERS = 2;
    static final int MAX_LENGTH = 100;
    /** Results returned to the public search page, within its 500-candidate query. */
    static final int PAGE_SIZE = 50;

    private final ObituaryNoticeRepository repository;

    public NoticeSearchService(ObituaryNoticeRepository repository) {
        this.repository = repository;
    }

    public record Result(int total, List<ObituaryNotice> notices) {
    }

    /**
     * Every word of the name must appear in the notice's name, in any order, ignoring case, accents,
     * hyphens and apostrophes ("tremblay jean" finds "Jean Tremblay").
     */
    @Transactional(readOnly = true)
    public Result search(String name) {
        validate(name);
        String normalized = normalize(name);
        List<String> terms = Arrays.asList(normalized.split(" "));
        // Query the database with the longest word, then keep notices that contain every word.
        String longest = terms.stream().max(Comparator.comparingInt(String::length)).orElseThrow();
        List<ObituaryNotice> matches = repository.findTop500BySearchNameContainingOrderByDeathDateDescIdDesc(longest)
                .stream()
                .filter(notice -> terms.stream().allMatch(term -> notice.getSearchName().contains(term)))
                .toList();
        return new Result(matches.size(), matches.stream().limit(PAGE_SIZE).toList());
    }

    /** Sample client matching must also consider notices beyond the public search's first page. */
    @Transactional(readOnly = true)
    public Result searchForMatching(String name) {
        validate(name);
        var terms = Arrays.asList(normalize(name).split(" "));
        String longest = terms.stream().max(Comparator.comparingInt(String::length)).orElseThrow();
        var matches = new ArrayList<ObituaryNotice>();
        var page = PageRequest.of(0, 500);
        Slice<ObituaryNotice> candidates;
        do {
            candidates = repository.findBySearchNameContainingOrderByDeathDateDescIdDesc(longest, page);
            candidates.stream().filter(notice -> terms.stream().allMatch(term -> notice.getSearchName().contains(term)))
                    .forEach(matches::add);
            page = page.next();
        } while (candidates.hasNext());
        return new Result(matches.size(), List.copyOf(matches));
    }

    static void validate(String name) {
        String normalized = normalize(name == null ? "" : name);
        if (name != null && name.strip().length() > MAX_LENGTH) {
            throw new InvalidNoticeSearchException("Search for at most " + MAX_LENGTH + " characters.");
        }
        if (normalized.codePoints().filter(Character::isLetter).count() < MIN_LETTERS) {
            throw new InvalidNoticeSearchException("Enter at least " + MIN_LETTERS + " letters to search.");
        }
    }

    @Transactional(readOnly = true)
    public Optional<ObituaryNotice> find(long id) {
        return repository.findById(id);
    }

    /** Same rules as the search_name column: lower case, no accents, hyphens become spaces, no apostrophes. */
    public static String normalize(String value) {
        String withoutAccents = Normalizer.normalize(value, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return withoutAccents.replace('-', ' ')
                .replace("'", "")
                .replace("’", "")
                .toLowerCase(Locale.ROOT)
                .strip()
                .replaceAll("\\s+", " ");
    }
}
