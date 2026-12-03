package com.musictransfer.matching;

/**
 * Lifecycle state of an individual track match inside a transfer job.
 */
public enum MatchStatus {
    AUTO_MATCHED,
    MANUAL_REVIEW_REQUIRED,
    MANUALLY_SELECTED,
    UNMATCHED,
    SKIPPED,
    UNAVAILABLE_SOURCE
}
