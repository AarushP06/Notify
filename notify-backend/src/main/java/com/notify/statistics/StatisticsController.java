package com.notify.statistics;

import java.time.LocalDate;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/statistics")
public class StatisticsController {
    private final StatisticsRepository repository;

    public StatisticsController(StatisticsRepository repository) {
        this.repository = repository;
    }

    @GetMapping("/overview")
    public ResponseEntity<OverviewResponse> overview(@RequestParam(required = false) String period) {
        Period selected;
        try {
            selected = Period.from(period == null ? "30d" : period);
        } catch (IllegalArgumentException exception) {
            return ResponseEntity.badRequest().build();
        }
        var counts = repository.overview(selected);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new OverviewResponse(counts.collectedNotices(), counts.candidateMatches(),
                        counts.openInvestigations(), counts.avgDaysToClose(), counts.previousCollectedNotices(),
                        counts.previousCandidateMatches(), counts.previousOpenInvestigations(),
                        counts.previousAvgDaysToClose(), counts.series(), counts.lastUpdated(),
                        counts.collectedNotices() > 0, counts.sample()));
    }

    public record OverviewResponse(long collectedNotices, long candidateMatches, long openInvestigations,
                                   Double avgDaysToClose, Long previousCollectedNotices,
                                   Long previousCandidateMatches, Long previousOpenInvestigations,
                                   Double previousAvgDaysToClose, List<StatisticsRepository.Point> series,
                                   LocalDate lastUpdated, boolean hasData, boolean sample) {
    }
}
