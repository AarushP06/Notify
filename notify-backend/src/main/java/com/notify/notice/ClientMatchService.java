package com.notify.notice;

import java.util.ArrayList;
import java.util.List;
import com.notify.notice.ClientMatchingRules.Attribute;
import com.notify.notice.ClientMatchingRules.Status;
import com.notify.notice.NoticeResponses.NoticeSummary;
import com.notify.notice.SyntheticClientCatalog.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** NTF-45: the only client source is the closed synthetic catalog; notices reuse NTF-44's stored source. */
@Service
public class ClientMatchService {
    private final SyntheticClientCatalog clients;
    private final NoticeSearchService notices;

    public ClientMatchService(SyntheticClientCatalog clients, NoticeSearchService notices) {
        this.clients = clients;
        this.notices = notices;
    }

    public record Match(Profile client, NoticeSummary notice, String noticeSource, Status status,
                        List<Attribute> matchingAttributes, List<Attribute> conflictingAttributes) { }
    public record SearchResult(String name, boolean syntheticClients, int total, int noticesSearched,
                               int noticeTotal, List<Match> matches, List<Match> conflicts) { }

    @Transactional(readOnly = true)
    public SearchResult search(String name) {
        NoticeSearchService.validate(name); // Reject before any source access.
        var found = notices.search(name);
        var matches = new ArrayList<Match>();
        var conflicts = new ArrayList<Match>();
        var profiles = clients.profiles();
        for (var notice : found.notices()) {
            for (var client : profiles) {
                ClientMatchingRules.compare(client, notice).ifPresent(comparison -> {
                    String source = notice.getSourceUrl() != null
                            && notice.getSourceUrl().startsWith("https://example.com/notify-dev/notices/")
                            ? "DEVELOPMENT_FIXTURE" : "STORED_NOTICE";
                    var match = new Match(client, NoticeSummary.from(notice), source, comparison.status(),
                            comparison.matchingAttributes(), comparison.conflictingAttributes());
                    (comparison.status() == Status.CONFLICTING_INFORMATION ? conflicts : matches).add(match);
                });
            }
        }
        return new SearchResult(name.strip(), true, matches.size(), found.notices().size(), found.total(),
                List.copyOf(matches), List.copyOf(conflicts));
    }
}
