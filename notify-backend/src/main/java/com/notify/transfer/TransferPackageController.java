package com.notify.transfer;

import java.net.URI;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

import com.notify.account.UserAccount;
import com.notify.account.UserAccountRepository;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * NTF-38 (US-04.1): an employee prepares the transfer package from a case closed as death confirmed,
 * and managers see the packages waiting for their review. Preparing is open to employees and managers
 * (the default API rule); /api/transfers is for managers only (see SecurityConfiguration).
 */
@RestController
@RequestMapping("/api")
public class TransferPackageController {

    private final TransferPackageService service;
    private final UserAccountRepository accounts;

    public TransferPackageController(TransferPackageService service, UserAccountRepository accounts) {
        this.service = service;
        this.accounts = accounts;
    }

    @PostMapping("/investigations/{id}/transfer")
    public ResponseEntity<TransferPackageResponse> prepare(@PathVariable UUID id, Authentication authentication) {
        var prepared = service.prepare(id, authentication.getName());
        return ResponseEntity.created(URI.create("/api/transfers/" + prepared.getId()))
                .cacheControl(CacheControl.noStore())
                .body(TransferPackageResponse.of(prepared, names()));
    }

    @GetMapping("/transfers")
    public ResponseEntity<List<TransferPackageResponse>> list() {
        var nameOf = names();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(service.list().stream().map(transfer -> TransferPackageResponse.of(transfer, nameOf)).toList());
    }

    @GetMapping("/transfers/{id}")
    public ResponseEntity<TransferPackageResponse> find(@PathVariable long id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(TransferPackageResponse.of(service.find(id), names()));
    }

    /** Staff names by auth subject, looked up once each; the subject itself if the account is gone. */
    private Function<String, String> names() {
        var cache = new HashMap<String, String>();
        return subject -> cache.computeIfAbsent(subject, key -> accounts.findByAuthSubject(key)
                .map(UserAccount::getFullName).orElse(key));
    }
}
