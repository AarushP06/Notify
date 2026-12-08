package com.notify.support;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SupportTicketRequest(
        @NotBlank(message = "Subject is required.")
        @Size(max = 200, message = "Subject must be 200 characters or fewer.") String subject,
        @NotBlank(message = "Description is required.")
        @Size(max = 5000, message = "Description must be 5000 characters or fewer.") String description) {
}
