package com.notify.support;

import java.util.List;

import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * NTF-42: clients submit tickets. NTF-43: managers list, answer and close them
 * (only managers reach the GET and reply/close endpoints, see SecurityConfiguration).
 */
@RestController
@RequestMapping("/api/support-tickets")
public class SupportTicketController {
    private final SupportTicketService service;
    private final SupportInboxService inbox;

    public SupportTicketController(SupportTicketService service, SupportInboxService inbox) {
        this.service = service;
        this.inbox = inbox;
    }

    @PostMapping
    public ResponseEntity<SupportTicketResponse> submit(@Valid @RequestBody SupportTicketRequest request,
                                                       Authentication authentication) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(service.submit(request, authentication.getName()));
    }

    /** The open list (open and answered tickets), or {@code ?view=closed} for closed tickets. */
    @GetMapping
    public ResponseEntity<List<SupportTicketViews.ManagerSummary>> list(
            @RequestParam(defaultValue = "open") String view) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(inbox.list("closed".equalsIgnoreCase(view)));
    }

    @GetMapping("/{id}")
    public ResponseEntity<SupportTicketViews.Details> find(@PathVariable long id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(inbox.find(id));
    }

    @PostMapping("/{id}/replies")
    public ResponseEntity<SupportTicketViews.Details> reply(@PathVariable long id,
                                                           @Valid @RequestBody SupportReplyRequest request,
                                                           Authentication manager) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(inbox.reply(id, request.message(), manager.getName()));
    }

    @PostMapping("/{id}/close")
    public ResponseEntity<SupportTicketViews.Details> close(@PathVariable long id, Authentication manager) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(inbox.close(id, manager.getName()));
    }
}
