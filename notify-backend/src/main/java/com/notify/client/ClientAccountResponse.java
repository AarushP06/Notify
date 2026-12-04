package com.notify.client;

import java.time.Instant;

public record ClientAccountResponse(Long id, String firstName, String lastName, String phoneNumber, Instant createdAt) {

    static ClientAccountResponse from(ClientAccount account) {
        return new ClientAccountResponse(account.getId(), account.getFirstName(), account.getLastName(),
                account.getPhoneNumber(), account.getCreatedAt());
    }
}
