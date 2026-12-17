package com.notify.investigation;

import java.time.Instant;

public record HistoryEntry(Type type, String title, String details, Instant timestamp, String authorName) {
    /** NTF-33 adds the transfer steps: prepared, approved, and rejected (which reopens the case). */
    public enum Type { MATCH_FOUND, MATCH_DECISION, NOTE_ADDED, EVIDENCE_ADDED, CASE_CLOSED,
        TRANSFER_PREPARED, TRANSFER_APPROVED, TRANSFER_REJECTED }
}
