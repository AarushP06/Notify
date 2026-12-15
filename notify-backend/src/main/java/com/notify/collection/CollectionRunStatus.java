package com.notify.collection;

public enum CollectionRunStatus {
    /** The run has started and is still collecting. */
    RUNNING,
    /** Every active source was collected. */
    COMPLETED,
    /** Some sources were collected, at least one failed. */
    COMPLETED_WITH_ERRORS,
    /** No source could be collected. */
    FAILED
}
