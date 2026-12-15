package com.notify.collection;

import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * NTF-48: employees and managers set the daily time notices are collected, and see recent runs.
 * Staff only: /api/** without a more specific rule needs EMPLOYEE or MANAGER (see SecurityConfiguration).
 */
@RestController
@RequestMapping("/api/collection-schedule")
public class CollectionScheduleController {

    private final CollectionScheduleService service;
    private final CollectionScheduler scheduler;

    public CollectionScheduleController(CollectionScheduleService service, CollectionScheduler scheduler) {
        this.service = service;
        this.scheduler = scheduler;
    }

    @GetMapping
    public ResponseEntity<CollectionScheduleResponse> current() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(CollectionScheduleResponse.of(service, scheduler));
    }

    /** One run with the result of each source and the notices it collected. */
    @GetMapping("/runs/{id}")
    public ResponseEntity<CollectionRunDetails> run(@PathVariable long id) {
        return service.runDetails(id)
                .map(details -> ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(details))
                .orElseGet(() -> ResponseEntity.notFound().cacheControl(CacheControl.noStore()).build());
    }

    /** Starts a collection now (202), or 409 when a run is already running. The schedule is unchanged. */
    @PostMapping("/runs")
    public ResponseEntity<Void> collectNow() {
        return ResponseEntity.status(service.collectNow() ? HttpStatus.ACCEPTED : HttpStatus.CONFLICT)
                .cacheControl(CacheControl.noStore()).build();
    }

    @PutMapping
    public ResponseEntity<CollectionScheduleResponse> save(@Valid @RequestBody CollectionScheduleRequest request,
                                                          Authentication employee) {
        service.save(request.time(), employee.getName());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(CollectionScheduleResponse.of(service, scheduler));
    }
}
