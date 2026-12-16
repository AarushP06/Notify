package com.notify.investigation;

import java.time.Instant;

public record HistoryEntry(Type type, String title, String details, Instant timestamp, String authorName) {
    public enum Type { MATCH_FOUND, MATCH_DECISION, NOTE_ADDED, EVIDENCE_ADDED, CASE_CLOSED }
}
