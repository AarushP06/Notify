package com.notify.transfer;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** A manager's new transfer destination. The address format depends on the method (checked by the service). */
public record TransferDestinationRequest(
        @NotNull(message = "Choose a destination team.")
        TransferTeam team,

        @NotNull(message = "Choose a delivery method.")
        DeliveryMethod method,

        @NotBlank(message = "Enter a delivery address.")
        @Size(max = 254, message = "The address must be 254 characters or fewer.")
        String address) {
}
