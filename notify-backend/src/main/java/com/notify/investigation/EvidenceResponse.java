package com.notify.investigation;

import java.time.Instant;

public record EvidenceResponse(long id, EvidenceCheck.Kind kind, String content, String label,
                               Instant addedAt, String addedBy, String addedByName) {
    static EvidenceResponse of(EvidenceCheck item, String authorName) {
        return new EvidenceResponse(item.getId(), item.getKind(), item.getContent(), null,
                item.getAddedAt(), item.getAddedBy(), authorName);
    }
}
