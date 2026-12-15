package com.notify.investigation;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Body of {@code POST /api/investigations/{id}/close}: the outcome and the closing note of the Close case
 * form (UC-10, Figure 66). Both are required when a case is closed.
 */
public record CloseInvestigationRequest(
        @NotNull(message = "Choose an outcome.") Outcome outcome,
        @NotBlank(message = "Write a closing note.") @Size(max = 1000, message = "Keep the closing note under 1000 characters.")
        String closingNote) {
}
