package com.notify.notice;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import com.notify.notice.SyntheticClientCatalog.Profile;

/** Explainable comparison, with no scores or death-status changes. Only available attributes are compared. */
final class ClientMatchingRules {
    enum Status { POTENTIAL_MATCH, AMBIGUOUS, CONFLICTING_INFORMATION }
    enum Attribute { NAME, BIRTH_YEAR, CITY }
    record Comparison(Status status, List<Attribute> matchingAttributes, List<Attribute> conflictingAttributes) { }

    private ClientMatchingRules() { }

    static Optional<Comparison> compare(Profile client, ObituaryNotice notice) {
        if (!NoticeSearchService.normalize(client.fullName()).equals(NoticeSearchService.normalize(notice.getFullName()))) {
            return Optional.empty();
        }
        var matching = new ArrayList<Attribute>();
        var conflicting = new ArrayList<Attribute>();
        matching.add(Attribute.NAME);
        if (client.birthYear() != null && notice.getBirthYear() != null) {
            (client.birthYear().equals(notice.getBirthYear()) ? matching : conflicting).add(Attribute.BIRTH_YEAR);
        }
        if (hasText(client.city()) && hasText(notice.getCity())) {
            (NoticeSearchService.normalize(client.city()).equals(NoticeSearchService.normalize(notice.getCity()))
                    ? matching : conflicting).add(Attribute.CITY);
        }
        Status status = !conflicting.isEmpty() ? Status.CONFLICTING_INFORMATION
                : matching.size() > 1 ? Status.POTENTIAL_MATCH : Status.AMBIGUOUS;
        return Optional.of(new Comparison(status, List.copyOf(matching), List.copyOf(conflicting)));
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
