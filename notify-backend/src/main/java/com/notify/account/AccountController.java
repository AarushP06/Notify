package com.notify.account;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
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
 * Manage User Accounts (NTF-3, US-01.6). Only managers reach these endpoints:
 * {@code /api/accounts/**} is restricted to MANAGER in {@code SecurityConfiguration}.
 */
@RestController
@RequestMapping("/api/accounts")
public class AccountController {

    private final AccountService accountService;

    public AccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    @GetMapping
    public ResponseEntity<List<AccountResponse>> list() {
        return noStore(accountService.list().stream().map(AccountResponse::from).toList());
    }

    @GetMapping("/{id}")
    public ResponseEntity<AccountResponse> get(@PathVariable UUID id) {
        return noStore(AccountResponse.from(accountService.get(id)));
    }

    @GetMapping("/{id}/activity")
    public ResponseEntity<List<AccountResponse.Activity>> activity(@PathVariable UUID id) {
        return noStore(accountService.history(id).stream().map(AccountResponse.Activity::from).toList());
    }

    @PostMapping
    public ResponseEntity<AccountResponse> create(@Valid @RequestBody AccountRequest request, Authentication manager) {
        var account = accountService.create(request, manager.getName());
        return ResponseEntity.created(URI.create("/api/accounts/" + account.getId()))
                .cacheControl(CacheControl.noStore())
                .body(AccountResponse.from(account));
    }

    @PutMapping("/{id}")
    public ResponseEntity<AccountResponse> update(@PathVariable UUID id, @Valid @RequestBody AccountRequest request,
                                                  Authentication manager) {
        return noStore(AccountResponse.from(accountService.update(id, request, manager.getName())));
    }

    private static <T> ResponseEntity<T> noStore(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }
}
