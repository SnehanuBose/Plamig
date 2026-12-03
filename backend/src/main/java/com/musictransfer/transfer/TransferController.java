package com.musictransfer.transfer;

import com.musictransfer.matching.ScoredCandidate;
import com.musictransfer.security.CurrentUserService;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * REST endpoints for starting transfers, polling progress, resolving ambiguous matches,
 * executing/resuming playlist transfers, and exporting results.
 */
@RestController
@RequestMapping("/api/transfers")
public class TransferController {

    private final TransferOrchestratorService orchestratorService;
    private final TransferAsyncRunner asyncRunner;
    private final CurrentUserService currentUserService;

    public TransferController(
            TransferOrchestratorService orchestratorService,
            TransferAsyncRunner asyncRunner,
            CurrentUserService currentUserService
    ) {
        this.orchestratorService = orchestratorService;
        this.asyncRunner = asyncRunner;
        this.currentUserService = currentUserService;
    }

    @PostMapping
    public ResponseEntity<TransferDtos.TransferJobResponse> startTransfer(
            @Valid @RequestBody TransferDtos.StartTransferRequest request,
            @RequestParam(defaultValue = "true") boolean async
    ) {
        TransferJobEntity job = orchestratorService.createTransferJob(request);
        if (async) {
            asyncRunner.runMatchingAsync(job.getId(), request.autoExecuteIfAllHighConfidence());
        } else {
            orchestratorService.processMatching(job.getId(), request.autoExecuteIfAllHighConfidence());
        }
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(orchestratorService.getTransferJob(job.getId()));
    }

    @GetMapping
    public ResponseEntity<List<TransferDtos.TransferJobResponse>> listTransfers() {
        return ResponseEntity.ok(orchestratorService.listUserTransfers());
    }

    @GetMapping("/{id}")
    public ResponseEntity<TransferDtos.TransferJobResponse> getTransfer(@PathVariable UUID id) {
        return ResponseEntity.ok(orchestratorService.getTransferJob(id));
    }

    @GetMapping("/{id}/status")
    public ResponseEntity<TransferDtos.TransferStatusResponse> getTransferStatus(@PathVariable UUID id) {
        return ResponseEntity.ok(orchestratorService.getTransferStatus(id));
    }

    @GetMapping("/{id}/matches")
    public ResponseEntity<List<TransferDtos.TrackMatchDto>> getMatches(@PathVariable UUID id) {
        return ResponseEntity.ok(orchestratorService.getTransferMatches(id));
    }

    @PatchMapping("/{id}/matches/{trackId}")
    public ResponseEntity<TransferDtos.TrackMatchDto> updateMatch(
            @PathVariable UUID id,
            @PathVariable UUID trackId,
            @Valid @RequestBody TransferDtos.UpdateTrackMatchRequest request
    ) {
        return ResponseEntity.ok(orchestratorService.updateTrackMatch(id, trackId, request));
    }

    @PostMapping("/{id}/matches/{trackId}/search")
    public ResponseEntity<List<ScoredCandidate>> manualSearch(
            @PathVariable UUID id,
            @PathVariable UUID trackId,
            @Valid @RequestBody TransferDtos.ManualSearchRequest request
    ) {
        return ResponseEntity.ok(orchestratorService.manualSearchForMatch(id, trackId, request.query()));
    }

    @PostMapping("/{id}/execute")
    public ResponseEntity<TransferDtos.TransferJobResponse> executeTransfer(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "true") boolean async
    ) {
        UUID userId = currentUserService.requireCurrentUserId();
        orchestratorService.requireOwnedJob(id, userId);
        if (async) {
            asyncRunner.runExecutionAsync(id);
        } else {
            orchestratorService.executeTransfer(id);
        }
        return ResponseEntity.accepted().body(orchestratorService.getTransferJob(id));
    }

    @GetMapping("/{id}/results")
    public ResponseEntity<TransferDtos.TransferResultsResponse> getResults(@PathVariable UUID id) {
        return ResponseEntity.ok(orchestratorService.getTransferResults(id));
    }

    @GetMapping("/{id}/export")
    public ResponseEntity<String> exportCsv(@PathVariable UUID id) {
        String csv = orchestratorService.exportTransferAsCsv(id);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"transfer-" + id + ".csv\"")
                .contentType(MediaType.parseMediaType("text/csv"))
                .body(csv);
    }
}
