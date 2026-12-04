package com.notify.client;

import java.net.URI;

import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Client registration (NTF-4). A visitor registers on Notify's "Create your client account" page;
 * the login is created in Auth0 and the client account in Notify. They then sign in with Auth0.
 */
@RestController
@RequestMapping("/api/clients")
public class ClientAccountController {

    private final ClientRegistrationService registrationService;

    public ClientAccountController(ClientRegistrationService registrationService) {
        this.registrationService = registrationService;
    }

    /** Public: a visitor who is not registered creates their account. */
    @PostMapping("/register")
    public ResponseEntity<ClientAccountResponse> register(@Valid @RequestBody ClientRegistrationRequest request) {
        var account = registrationService.register(request);
        return ResponseEntity.created(URI.create("/api/clients/me"))
                .cacheControl(CacheControl.noStore())
                .body(ClientAccountResponse.from(account));
    }

    /** Signed in: the client account linked to the Auth0 user, or 404 when there is none. */
    @GetMapping("/me")
    public ResponseEntity<ClientAccountResponse> currentClient(@AuthenticationPrincipal Jwt jwt) {
        return registrationService.findByAuthSubject(jwt.getSubject())
                .map(account -> ResponseEntity.ok()
                        .cacheControl(CacheControl.noStore())
                        .body(ClientAccountResponse.from(account)))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .cacheControl(CacheControl.noStore())
                        .build());
    }
}
