package com.notify.support;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** NTF-43: a signed-in client's own support tickets (/api/clients/me/** is CLIENT only). */
@RestController
@RequestMapping("/api/clients/me/support-tickets")
public class ClientSupportTicketController {
    private final ClientSupportTicketService service;

    public ClientSupportTicketController(ClientSupportTicketService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<SupportTicketViews.ClientTickets> list(Authentication client) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.list(client.getName()));
    }

    /** Opening a ticket marks its reply as seen, which clears the client's notification. */
    @GetMapping("/{id}")
    public ResponseEntity<SupportTicketViews.Details> open(@PathVariable long id, Authentication client) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.open(id, client.getName()));
    }
}
