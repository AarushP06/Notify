package com.notify.support;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** NTF-43: a manager's reply to a ticket. */
public record SupportReplyRequest(
        @NotBlank(message = "Write a reply before sending it.")
        @Size(max = 5000, message = "The reply must be 5000 characters or fewer.") String message) {
}
