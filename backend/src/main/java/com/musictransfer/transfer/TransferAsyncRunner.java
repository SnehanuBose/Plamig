package com.musictransfer.transfer;

import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * Dispatches matching and transfer execution onto the dedicated background executor.
 */
@Service
public class TransferAsyncRunner {

    private final TransferOrchestratorService orchestratorService;

    public TransferAsyncRunner(TransferOrchestratorService orchestratorService) {
        this.orchestratorService = orchestratorService;
    }

    @Async("transferTaskExecutor")
    public void runMatchingAsync(UUID jobId, boolean autoExecuteIfAllHighConfidence) {
        orchestratorService.processMatching(jobId, autoExecuteIfAllHighConfidence);
    }

    @Async("transferTaskExecutor")
    public void runExecutionAsync(UUID jobId) {
        orchestratorService.executeTransfer(jobId);
    }
}
