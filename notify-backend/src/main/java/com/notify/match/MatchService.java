package com.notify.match;

import java.time.Clock;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class MatchService {
    private final CandidateMatchRepository matches;
    private final MatchDecisionRepository decisions;
    private final MatchComparisonService comparison;
    private final Clock clock;

    public MatchService(CandidateMatchRepository matches, MatchDecisionRepository decisions,
                        MatchComparisonService comparison, Clock clock) {
        this.matches = matches;
        this.decisions = decisions;
        this.comparison = comparison;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public MatchResponse find(UUID id) {
        return MatchResponse.from(matches.findDetails(id).orElseThrow(MatchService::notFound), comparison);
    }

    @Transactional
    public MatchResponse decide(UUID id, MatchDecision.Decision decision, String reason, String decidedBy) {
        var match = matches.findForDecision(id).orElseThrow(MatchService::notFound);
        var at = clock.instant();
        match.decide(decision, reason, decidedBy, at);
        decisions.save(new MatchDecision(match, decision, reason, at, decidedBy));
        return MatchResponse.from(match, comparison);
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Match not found");
    }
}
