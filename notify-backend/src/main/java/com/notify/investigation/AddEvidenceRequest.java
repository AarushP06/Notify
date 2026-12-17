package com.notify.investigation;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** NTF-47 accepts notes and links only. A link's URL is its display label. */
public record AddEvidenceRequest(
        @NotBlank String kind,
        @NotBlank @Size(max = 2000) String content) {
}
