package com.notify.investigation;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Investigation list, case detail, close, evidence and history endpoints for employees and managers.
 * {@code id} is the NTF-46 case (candidate match) ID.
 */
@RestController
@RequestMapping("/api/investigations")
public class InvestigationController {

    private final InvestigationService service;
    private final InvestigationEvidenceService evidenceService;

    public InvestigationController(InvestigationService service, InvestigationEvidenceService evidenceService) {
        this.service = service;
        this.evidenceService = evidenceService;
    }

    /** The Investigations list, newest first. */
    @GetMapping
    public ResponseEntity<List<InvestigationSummary>> list() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.list());
    }

    @GetMapping("/{id}")
    public ResponseEntity<InvestigationResponse> find(@PathVariable UUID id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.find(id));
    }

    @PostMapping("/{id}/close")
    public ResponseEntity<InvestigationResponse> close(@PathVariable UUID id,
                                                       @Valid @RequestBody CloseInvestigationRequest request,
                                                       Authentication authentication) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(service.close(id, request, authentication.getName()));
    }

    @PostMapping("/{id}/evidence")
    public ResponseEntity<EvidenceResponse> addEvidence(@PathVariable UUID id,
            @Valid @RequestBody AddEvidenceRequest request, Authentication authentication) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(evidenceService.add(id, request, authentication.getName()));
    }

    @GetMapping("/{id}/evidence")
    public ResponseEntity<List<EvidenceResponse>> evidence(@PathVariable UUID id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(evidenceService.evidence(id));
    }

    @GetMapping("/{id}/history")
    public ResponseEntity<List<HistoryEntry>> history(@PathVariable UUID id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(evidenceService.history(id));
    }
}
