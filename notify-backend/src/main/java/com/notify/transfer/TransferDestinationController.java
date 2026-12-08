package com.notify.transfer;

import java.net.URI;

import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * NTF-24: where transfers are sent. Only managers reach these endpoints (see SecurityConfiguration).
 */
@RestController
@RequestMapping("/api/transfer-destinations")
public class TransferDestinationController {

    private final TransferDestinationService service;

    public TransferDestinationController(TransferDestinationService service) {
        this.service = service;
    }

    @GetMapping("/current")
    public ResponseEntity<TransferDestinationResponse> current() {
        return service.current()
                .map(destination -> ResponseEntity.ok().cacheControl(CacheControl.noStore())
                        .body(TransferDestinationResponse.from(destination)))
                .orElseGet(() -> ResponseEntity.notFound().cacheControl(CacheControl.noStore()).build());
    }

    @PostMapping
    public ResponseEntity<TransferDestinationResponse> save(@Valid @RequestBody TransferDestinationRequest request,
                                                           Authentication manager) {
        var saved = service.save(request, manager.getName());
        return ResponseEntity.created(URI.create("/api/transfer-destinations/current"))
                .cacheControl(CacheControl.noStore())
                .body(TransferDestinationResponse.from(saved));
    }
}
