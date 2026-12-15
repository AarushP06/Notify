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
 * NTF-40 (US-03.3): open an investigation and close it as death confirmed (InvestigationController in
 * UC-10, Figure 61). Employees and managers only (the default API rule in SecurityConfiguration).
 * {@code id} is the NTF-46 case (candidate match) ID. The investigations list is not part of NTF-40.
 */
@RestController
@RequestMapping("/api/investigations")
public class InvestigationController {

    private final InvestigationService service;

    public InvestigationController(InvestigationService service) {
        this.service = service;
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
}
