package com.musictransfer.transfer;

/**
 * Per-track destination insertion and verification status inside a transfer job.
 */
public enum TransferItemStatus {
    PENDING,
    TRANSFERRED,
    FAILED,
    SKIPPED,
    UNMATCHED
}
