package com.notify.match;

import java.time.Clock;
import java.util.UUID;
import com.notify.account.UserAccount;
import com.notify.account.UserAccountRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class MatchService {
    private final CandidateMatchRepository matches;
    private final MatchDecisionRepository decisions;
    private final MatchComparisonService comparison;
    private final UserAccountRepository accounts;
    private final Clock clock;

    public MatchService(CandidateMatchRepository matches, MatchDecisionRepository decisions,
                        MatchComparisonService comparison, UserAccountRepository accounts, Clock clock) {
        this.matches = matches;
        this.decisions = decisions;
        this.comparison = comparison;
        this.accounts = accounts;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public MatchResponse find(UUID id) {
        var match = matches.findDetails(id).orElseThrow(MatchService::notFound);
        return MatchResponse.from(match, comparison, decidedByName(match.getDecidedBy()));
    }

    @Transactional
    public MatchResponse decide(UUID id, MatchDecision.Decision decision, String reason, String decidedBy) {
        var match = matches.findForDecision(id).orElseThrow(MatchService::notFound);
        var at = clock.instant();
        match.decide(decision, reason, decidedBy, at);
        decisions.save(new MatchDecision(match, decision, reason, at, decidedBy));
        return MatchResponse.from(match, comparison, decidedByName(match.getDecidedBy()));
    }

    private String decidedByName(String decidedBy) {
        if (decidedBy == null) return null;
        return accounts.findByAuthSubject(decidedBy).map(UserAccount::getFullName).orElse(decidedBy);
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Match not found");
    }
}
