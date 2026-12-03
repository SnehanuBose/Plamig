package com.musictransfer.transfer;

/**
 * Overall lifecycle state of a playlist transfer job.
 */
public enum TransferStatus {
    CREATED,
    EXTRACTING,
    MATCHING,
    AWAITING_REVIEW,
    TRANSFERRING,
    VERIFYING,
    COMPLETED,
    COMPLETED_WITH_PARTIAL_FAILURES,
    PAUSED_QUOTA_EXCEEDED,
    FAILED
}
