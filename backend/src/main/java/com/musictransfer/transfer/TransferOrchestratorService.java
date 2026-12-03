package com.musictransfer.transfer;

import com.musictransfer.config.AppProperties;
import com.musictransfer.exception.BadRequestException;
import com.musictransfer.exception.PlatformApiException;
import com.musictransfer.exception.QuotaExceededException;
import com.musictransfer.exception.ResourceNotFoundException;
import com.musictransfer.integration.common.DestinationAddedItem;
import com.musictransfer.integration.common.DestinationPlaylist;
import com.musictransfer.integration.common.DestinationTrackCandidate;
import com.musictransfer.integration.common.NormalizedTrackQuery;
import com.musictransfer.integration.common.PlatformAdapterRegistry;
import com.musictransfer.integration.common.PlatformPlaylist;
import com.musictransfer.integration.common.PlatformPlaylistItem;
import com.musictransfer.integration.common.PlatformType;
import com.musictransfer.integration.common.TokenAwarePlatformClient;
import com.musictransfer.matching.MatchStatus;
import com.musictransfer.matching.ScoredCandidate;
import com.musictransfer.matching.SongMatchingEngine;
import com.musictransfer.matching.TrackMatchEntity;
import com.musictransfer.matching.TrackMatchRepository;
import com.musictransfer.matching.TrackMetadataNormalizer;
import com.musictransfer.security.CurrentUserService;
import com.musictransfer.track.TrackEntity;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Orchestrates the complete cross-platform playlist transfer lifecycle with idempotency,
 * manual match review, duplicate-playlist prevention, and destination verification.
 */
@Slf4j
@Service
public class TransferOrchestratorService {

    private final CurrentUserService currentUserService;
    private final PlatformAdapterRegistry adapterRegistry;
    private final TokenAwarePlatformClient tokenClient;
    private final TransferJobRepository jobRepository;
    private final TrackMatchRepository matchRepository;
    private final TransferResultRepository resultRepository;
    private final TransferPersistenceHelper persistence;
    private final SongMatchingEngine matchingEngine;
    private final TrackMetadataNormalizer normalizer;
    private final AppProperties properties;

    public TransferOrchestratorService(
            CurrentUserService currentUserService,
            PlatformAdapterRegistry adapterRegistry,
            TokenAwarePlatformClient tokenClient,
            TransferJobRepository jobRepository,
            TrackMatchRepository matchRepository,
            TransferResultRepository resultRepository,
            TransferPersistenceHelper persistence,
            SongMatchingEngine matchingEngine,
            TrackMetadataNormalizer normalizer,
            AppProperties properties
    ) {
        this.currentUserService = currentUserService;
        this.adapterRegistry = adapterRegistry;
        this.tokenClient = tokenClient;
        this.jobRepository = jobRepository;
        this.matchRepository = matchRepository;
        this.resultRepository = resultRepository;
        this.persistence = persistence;
        this.matchingEngine = matchingEngine;
        this.normalizer = normalizer;
        this.properties = properties;
    }

    public TransferJobEntity createTransferJob(TransferDtos.StartTransferRequest request) {
        if (!request.sourcePlatform().isSupportedSource()) {
            throw new BadRequestException("UNSUPPORTED_SOURCE", "Unsupported source platform: " + request.sourcePlatform());
        }
        if (!request.destinationPlatform().isSupportedDestination()) {
            throw new BadRequestException("UNSUPPORTED_DESTINATION", "Unsupported destination platform: " + request.destinationPlatform());
        }

        UUID userId = currentUserService.requireCurrentUserId();
        String playlistId = adapterRegistry.getAdapter(request.sourcePlatform())
                .extractPlaylistId(request.playlistUrl());

        // Verify both platforms are connected before starting.
        PlatformPlaylist playlist = tokenClient.execute(
                userId,
                request.sourcePlatform(),
                (adapter, token) -> adapter.getPlaylistMetadata(token, playlistId)
        );
        List<PlatformPlaylistItem> items = tokenClient.execute(
                userId,
                request.sourcePlatform(),
                (adapter, token) -> adapter.getPlaylistItems(token, playlistId)
        );

        if (items.isEmpty()) {
            throw new BadRequestException("EMPTY_PLAYLIST", "Cannot transfer an empty playlist (0 tracks found).");
        }

        return persistence.createJobWithTracks(
                userId,
                request.sourcePlatform(),
                request.destinationPlatform(),
                playlist,
                items,
                request.destinationPublic()
        );
    }

    public void processMatching(UUID jobId, boolean autoExecuteIfAllHighConfidence) {
        TransferJobEntity job = jobRepository.findById(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Transfer job not found: " + jobId));

        persistence.updateProgress(jobId, TransferStatus.MATCHING, "SEARCHING_MATCHES", null, 0);
        List<TrackMatchEntity> matches = matchRepository.findByTransferJobIdOrderByPositionIndexAsc(jobId);

        // Deduplicate searches within the same playlist so repeated tracks spend only 1 search call.
        Map<String, List<DestinationTrackCandidate>> sessionCandidates = new HashMap<>();
        int processed = 0;
        boolean requiresReview = false;

        try {
            for (TrackMatchEntity match : matches) {
                TrackEntity track = match.getTrack();
                persistence.updateProgress(jobId, TransferStatus.MATCHING, "MATCHING_TRACKS", track.getTitle(), processed);

                if (!match.isPlayableSource()) {
                    persistence.saveTrackMatchEvaluation(
                            match.getId(), MatchStatus.UNAVAILABLE_SOURCE, 0.0, null, List.of()
                    );
                    processed++;
                    continue;
                }

                NormalizedTrackQuery query = toTrackQuery(track, null);
                String cacheKey = buildCacheKey(track);

                List<DestinationTrackCandidate> candidates = sessionCandidates.get(cacheKey);
                if (candidates == null) {
                    candidates = persistence.findValidCachedCandidates(job.getDestinationPlatform(), cacheKey)
                            .orElse(null);
                    if (candidates == null) {
                        candidates = tokenClient.execute(
                                job.getUserId(),
                                job.getDestinationPlatform(),
                                (adapter, token) -> adapter.searchTracks(
                                        token, query, properties.getYoutube().getSearchMaxResults()
                                )
                        );
                        persistence.saveCachedCandidates(
                                job.getDestinationPlatform(),
                                cacheKey,
                                candidates,
                                properties.getYoutube().getCacheTtlDays()
                        );
                    }
                    sessionCandidates.put(cacheKey, candidates);
                }

                SongMatchingEngine.MatchEvaluation evaluation = matchingEngine.evaluate(query, candidates);
                ScoredCandidate autoSelected = evaluation.matchStatus() == MatchStatus.AUTO_MATCHED
                        ? evaluation.bestCandidate()
                        : null;
                if (evaluation.matchStatus() == MatchStatus.MANUAL_REVIEW_REQUIRED
                        || evaluation.matchStatus() == MatchStatus.UNMATCHED) {
                    requiresReview = true;
                }
                persistence.saveTrackMatchEvaluation(
                        match.getId(),
                        evaluation.matchStatus(),
                        evaluation.bestScore(),
                        autoSelected,
                        evaluation.topCandidates()
                );
                processed++;
            }

            if (autoExecuteIfAllHighConfidence && !requiresReview) {
                persistence.refreshMatchSummaryCounts(jobId, TransferStatus.TRANSFERRING, "READY_TO_TRANSFER", null);
                executeTransfer(jobId);
            } else {
                persistence.refreshMatchSummaryCounts(
                        jobId,
                        TransferStatus.AWAITING_REVIEW,
                        requiresReview ? "MANUAL_REVIEW_REQUIRED" : "READY_FOR_CONFIRMATION",
                        null
                );
            }
        } catch (QuotaExceededException ex) {
            log.warn("Quota exceeded during matching for job={}: {}", jobId, ex.getMessage());
            persistence.refreshMatchSummaryCounts(
                    jobId,
                    TransferStatus.PAUSED_QUOTA_EXCEEDED,
                    "QUOTA_EXCEEDED",
                    ex.getMessage()
            );
        } catch (RuntimeException ex) {
            log.error("Matching failed for job={}: {}", jobId, ex.getMessage(), ex);
            persistence.markJobFailed(jobId, TransferStatus.FAILED, "MATCHING_FAILED", ex.getMessage());
        }
    }

    public TransferDtos.TrackMatchDto updateTrackMatch(
            UUID jobId,
            UUID trackMatchId,
            TransferDtos.UpdateTrackMatchRequest request
    ) {
        UUID userId = currentUserService.requireCurrentUserId();
        TransferJobEntity job = requireOwnedJob(jobId, userId);
        if (job.getStatus() == TransferStatus.TRANSFERRING || job.getStatus() == TransferStatus.VERIFYING) {
            throw new BadRequestException("TRANSFER_IN_PROGRESS", "Cannot modify matches while transfer is executing.");
        }

        TrackMatchEntity match = matchRepository.findByIdAndTransferJobId(trackMatchId, jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Track match not found: " + trackMatchId));

        if (request.action() == TransferDtos.MatchResolutionAction.SKIP) {
            persistence.saveTrackMatchEvaluation(
                    match.getId(),
                    MatchStatus.SKIPPED,
                    0.0,
                    null,
                    persistence.deserializeCandidates(match.getCandidatesJson())
            );
        } else {
            if (request.destinationTrackId() == null || request.destinationTrackId().isBlank()) {
                throw new BadRequestException("DESTINATION_TRACK_REQUIRED", "destinationTrackId is required.");
            }
            List<ScoredCandidate> existingCandidates = persistence.deserializeCandidates(match.getCandidatesJson());
            ScoredCandidate chosen = existingCandidates.stream()
                    .filter(c -> c.destinationTrackId().equals(request.destinationTrackId()))
                    .findFirst()
                    .orElseGet(() -> new ScoredCandidate(
                            request.destinationTrackId(),
                            request.destinationTitle() != null ? request.destinationTitle() : match.getTrack().getTitle(),
                            request.destinationArtist() != null ? request.destinationArtist() : match.getTrack().getPrimaryArtist(),
                            null,
                            request.destinationDurationMs() != null ? request.destinationDurationMs() : 0,
                            false,
                            match.getTrack().getDetectedVersion(),
                            1.0,
                            com.musictransfer.matching.ConfidenceCategory.HIGH,
                            "Manually selected by user",
                            "https://music.youtube.com/watch?v=" + request.destinationTrackId(),
                            List.of()
                    ));
            persistence.saveTrackMatchEvaluation(
                    match.getId(),
                    MatchStatus.MANUALLY_SELECTED,
                    chosen.confidenceScore(),
                    chosen,
                    existingCandidates
            );
        }

        persistence.refreshMatchSummaryCounts(jobId, job.getStatus(), job.getCurrentStage(), null);
        TrackMatchEntity updated = matchRepository.findById(match.getId()).orElseThrow();
        return toTrackMatchDto(updated);
    }

    public List<ScoredCandidate> manualSearchForMatch(UUID jobId, UUID trackMatchId, String queryOverride) {
        UUID userId = currentUserService.requireCurrentUserId();
        TransferJobEntity job = requireOwnedJob(jobId, userId);
        TrackMatchEntity match = matchRepository.findByIdAndTransferJobId(trackMatchId, jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Track match not found: " + trackMatchId));

        NormalizedTrackQuery query = toTrackQuery(match.getTrack(), queryOverride);
        List<DestinationTrackCandidate> rawCandidates = tokenClient.execute(
                userId,
                job.getDestinationPlatform(),
                (adapter, token) -> adapter.searchTracks(token, query, properties.getYoutube().getSearchMaxResults())
        );

        SongMatchingEngine.MatchEvaluation evaluation = matchingEngine.evaluate(query, rawCandidates);
        persistence.saveTrackMatchEvaluation(
                match.getId(),
                match.getMatchStatus(),
                match.getConfidenceScore(),
                null,
                evaluation.topCandidates()
        );
        return evaluation.topCandidates();
    }

    public void executeTransfer(UUID jobId) {
        TransferJobEntity job = jobRepository.findById(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Transfer job not found: " + jobId));

        persistence.updateProgress(jobId, TransferStatus.TRANSFERRING, "CREATING_DESTINATION_PLAYLIST", null, 0);

        try {
            String destinationPlaylistId = ensureDestinationPlaylist(job);
            List<TrackMatchEntity> matches = matchRepository.findByTransferJobIdOrderByPositionIndexAsc(jobId);

            // Initialize idempotent TransferResult rows up front.
            List<TransferResultEntity> results = new ArrayList<>(matches.size());
            for (TrackMatchEntity match : matches) {
                results.add(persistence.getOrCreateResult(jobId, match));
            }

            int processed = 0;
            int insertedSoFar = (int) results.stream()
                    .filter(r -> r.getStatus() == TransferItemStatus.TRANSFERRED)
                    .count();

            for (int i = 0; i < matches.size(); i++) {
                TrackMatchEntity match = matches.get(i);
                TransferResultEntity result = results.get(i);
                persistence.updateProgress(
                        jobId,
                        TransferStatus.TRANSFERRING,
                        "ADDING_TRACKS",
                        match.getTrack().getTitle(),
                        processed
                );

                // Idempotency: never re-add already-transferred tracks on retry.
                if (result.getStatus() == TransferItemStatus.TRANSFERRED) {
                    processed++;
                    continue;
                }

                if (!match.isPlayableSource() || match.getMatchStatus() == MatchStatus.SKIPPED
                        || match.getMatchStatus() == MatchStatus.UNAVAILABLE_SOURCE) {
                    persistence.saveResultState(
                            result.getId(),
                            null,
                            null,
                            TransferItemStatus.SKIPPED,
                            result.getAttemptCount(),
                            true,
                            match.getSourceUnavailableReason()
                    );
                    processed++;
                    continue;
                }

                if (match.getSelectedDestinationTrackId() == null || match.getSelectedDestinationTrackId().isBlank()) {
                    persistence.saveResultState(
                            result.getId(),
                            null,
                            null,
                            TransferItemStatus.UNMATCHED,
                            result.getAttemptCount(),
                            true,
                            "No destination match selected"
                    );
                    processed++;
                    continue;
                }

                // Compute contiguous destination position for items transferred up to this source index.
                int targetPosition = countTransferredBefore(results, match.getPositionIndex());
                int attempts = result.getAttemptCount() + 1;
                try {
                    String destTrackId = match.getSelectedDestinationTrackId();
                    DestinationAddedItem added = tokenClient.execute(
                            job.getUserId(),
                            job.getDestinationPlatform(),
                            (adapter, token) -> adapter.addTrackToPlaylist(
                                    token, destinationPlaylistId, destTrackId, targetPosition
                            )
                    );
                    result.setStatus(TransferItemStatus.TRANSFERRED);
                    result.setDestinationTrackId(destTrackId);
                    persistence.saveResultState(
                            result.getId(),
                            destTrackId,
                            added.playlistItemId(),
                            TransferItemStatus.TRANSFERRED,
                            attempts,
                            false,
                            null
                    );
                    insertedSoFar++;
                } catch (QuotaExceededException ex) {
                    throw ex;
                } catch (PlatformApiException ex) {
                    if (ex.getHttpStatus() == 401) {
                        throw ex;
                    }
                    persistence.saveResultState(
                            result.getId(),
                            match.getSelectedDestinationTrackId(),
                            null,
                            TransferItemStatus.FAILED,
                            attempts,
                            false,
                            ex.getMessage()
                    );
                }
                processed++;
            }

            verifyAndFinalize(job, destinationPlaylistId);
        } catch (QuotaExceededException ex) {
            log.warn("Quota exceeded while executing job={}: {}", jobId, ex.getMessage());
            persistence.finalizeTransferCounts(
                    jobId,
                    TransferStatus.PAUSED_QUOTA_EXCEEDED,
                    "PAUSED_QUOTA_EXCEEDED",
                    ex.getMessage()
            );
        } catch (RuntimeException ex) {
            log.error("Transfer execution failed for job={}: {}", jobId, ex.getMessage(), ex);
            persistence.finalizeTransferCounts(
                    jobId,
                    TransferStatus.FAILED,
                    "TRANSFER_FAILED",
                    ex.getMessage()
            );
        }
    }

    private String ensureDestinationPlaylist(TransferJobEntity job) {
        if (job.getDestinationPlaylistId() != null && !job.getDestinationPlaylistId().isBlank()) {
            try {
                DestinationPlaylist existing = tokenClient.execute(
                        job.getUserId(),
                        job.getDestinationPlatform(),
                        (adapter, token) -> adapter.getPlaylistDetails(token, job.getDestinationPlaylistId())
                );
                persistence.saveDestinationPlaylist(job.getId(), existing.playlistId(), existing.externalUrl());
                return existing.playlistId();
            } catch (ResourceNotFoundException ignored) {
                log.warn("Previously stored destination playlist {} no longer exists; recreating",
                        job.getDestinationPlaylistId());
            }
        }

        DestinationPlaylist created = tokenClient.execute(
                job.getUserId(),
                job.getDestinationPlatform(),
                (adapter, token) -> adapter.createPlaylist(
                        token,
                        job.getSourcePlaylistName(),
                        "Transferred from " + job.getSourcePlatform().name() + " via Plamig",
                        job.isDestinationPublic()
                )
        );
        persistence.saveDestinationPlaylist(job.getId(), created.playlistId(), created.externalUrl());
        return created.playlistId();
    }

    private void verifyAndFinalize(TransferJobEntity job, String destinationPlaylistId) {
        persistence.updateProgress(job.getId(), TransferStatus.VERIFYING, "VERIFYING_DESTINATION_PLAYLIST", null, job.getTotalTracks());

        DestinationPlaylist verifiedPlaylist = tokenClient.execute(
                job.getUserId(),
                job.getDestinationPlatform(),
                (adapter, token) -> adapter.getPlaylistDetails(token, destinationPlaylistId)
        );
        List<String> actualTrackIds = tokenClient.execute(
                job.getUserId(),
                job.getDestinationPlatform(),
                (adapter, token) -> adapter.getPlaylistTrackIds(token, destinationPlaylistId)
        );
        persistence.saveDestinationPlaylist(job.getId(), verifiedPlaylist.playlistId(), verifiedPlaylist.externalUrl());

        Map<String, Integer> availableCounts = new HashMap<>();
        for (String id : actualTrackIds) {
            availableCounts.merge(id, 1, Integer::sum);
        }

        List<TransferResultEntity> results = resultRepository.findByTransferJobIdOrderByPositionIndexAsc(job.getId());
        boolean anyFailures = false;
        for (TransferResultEntity result : results) {
            if (result.getStatus() == TransferItemStatus.TRANSFERRED) {
                String destId = result.getDestinationTrackId();
                int remaining = availableCounts.getOrDefault(destId, 0);
                if (remaining > 0) {
                    availableCounts.put(destId, remaining - 1);
                    persistence.saveResultState(
                            result.getId(),
                            destId,
                            result.getDestinationPlaylistItemId(),
                            TransferItemStatus.TRANSFERRED,
                            result.getAttemptCount(),
                            true,
                            null
                    );
                } else {
                    anyFailures = true;
                    persistence.saveResultState(
                            result.getId(),
                            destId,
                            result.getDestinationPlaylistItemId(),
                            TransferItemStatus.FAILED,
                            result.getAttemptCount(),
                            false,
                            "Track was not present in destination playlist during verification"
                    );
                }
            } else if (result.getStatus() == TransferItemStatus.FAILED) {
                anyFailures = true;
            }
        }

        TransferStatus finalStatus = anyFailures
                ? TransferStatus.COMPLETED_WITH_PARTIAL_FAILURES
                : TransferStatus.COMPLETED;
        String finalStage = anyFailures ? "COMPLETED_WITH_PARTIAL_FAILURES" : "VERIFIED_COMPLETED";
        persistence.finalizeTransferCounts(job.getId(), finalStatus, finalStage, null);
    }

    @Transactional(readOnly = true)
    public TransferDtos.TransferJobResponse getTransferJob(UUID jobId) {
        UUID userId = currentUserService.requireCurrentUserId();
        return toJobResponse(requireOwnedJob(jobId, userId));
    }

    @Transactional(readOnly = true)
    public List<TransferDtos.TransferJobResponse> listUserTransfers() {
        UUID userId = currentUserService.requireCurrentUserId();
        return jobRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(this::toJobResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public TransferDtos.TransferStatusResponse getTransferStatus(UUID jobId) {
        UUID userId = currentUserService.requireCurrentUserId();
        TransferJobEntity job = requireOwnedJob(jobId, userId);
        return new TransferDtos.TransferStatusResponse(
                job.getId(),
                job.getStatus(),
                job.getCurrentStage(),
                job.getCurrentTrackName(),
                job.getProcessedTracks(),
                job.getTotalTracks(),
                job.getHighConfidenceCount(),
                job.getManualRequiredCount(),
                job.getUnmatchedCount(),
                job.getSuccessfulTracks(),
                job.getFailedTracks(),
                job.getSkippedTracks(),
                job.getDestinationPlaylistId(),
                job.getDestinationPlaylistUrl(),
                job.getErrorMessage()
        );
    }

    @Transactional(readOnly = true)
    public List<TransferDtos.TrackMatchDto> getTransferMatches(UUID jobId) {
        UUID userId = currentUserService.requireCurrentUserId();
        requireOwnedJob(jobId, userId);
        return matchRepository.findByTransferJobIdOrderByPositionIndexAsc(jobId).stream()
                .map(this::toTrackMatchDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public TransferDtos.TransferResultsResponse getTransferResults(UUID jobId) {
        UUID userId = currentUserService.requireCurrentUserId();
        TransferJobEntity job = requireOwnedJob(jobId, userId);
        List<TransferResultEntity> results = resultRepository.findByTransferJobIdOrderByPositionIndexAsc(jobId);

        List<TransferDtos.TransferResultItemDto> items = results.stream()
                .map(r -> new TransferDtos.TransferResultItemDto(
                        r.getId(),
                        r.getPositionIndex(),
                        r.getTrack().getSourceTrackId(),
                        r.getTrack().getTitle(),
                        r.getTrack().getPrimaryArtist(),
                        r.getDestinationTrackId(),
                        r.getTrackMatch().getSelectedDestinationTitle(),
                        r.getDestinationTrackId() != null
                                ? "https://music.youtube.com/watch?v=" + r.getDestinationTrackId()
                                : null,
                        r.getStatus(),
                        r.getAttemptCount(),
                        r.isVerified(),
                        r.getErrorMessage()
                ))
                .toList();

        return new TransferDtos.TransferResultsResponse(
                job.getId(),
                job.getStatus(),
                job.getSourcePlaylistName(),
                job.getDestinationPlaylistId(),
                job.getDestinationPlaylistUrl(),
                job.getTotalTracks(),
                job.getSuccessfulTracks(),
                job.getUnmatchedCount(),
                job.getSkippedTracks(),
                job.getFailedTracks(),
                items
        );
    }

    @Transactional(readOnly = true)
    public String exportTransferAsCsv(UUID jobId) {
        UUID userId = currentUserService.requireCurrentUserId();
        requireOwnedJob(jobId, userId);
        List<TrackMatchEntity> matches = matchRepository.findByTransferJobIdOrderByPositionIndexAsc(jobId);
        StringBuilder sb = new StringBuilder();
        sb.append("position,title,primary_artist,album,duration_ms,isrc,match_status,confidence,destination_id,destination_url\n");
        for (TrackMatchEntity m : matches) {
            TrackEntity t = m.getTrack();
            String destUrl = m.getSelectedDestinationTrackId() != null
                    ? "https://music.youtube.com/watch?v=" + m.getSelectedDestinationTrackId()
                    : "";
            sb.append(m.getPositionIndex()).append(',')
                    .append(csvEscape(t.getTitle())).append(',')
                    .append(csvEscape(t.getPrimaryArtist())).append(',')
                    .append(csvEscape(t.getAlbumName())).append(',')
                    .append(t.getDurationMs()).append(',')
                    .append(csvEscape(t.getIsrc())).append(',')
                    .append(m.getMatchStatus()).append(',')
                    .append(m.getConfidenceScore()).append(',')
                    .append(csvEscape(m.getSelectedDestinationTrackId())).append(',')
                    .append(csvEscape(destUrl)).append('\n');
        }
        return sb.toString();
    }

    public TransferJobEntity requireOwnedJob(UUID jobId, UUID userId) {
        return jobRepository.findByIdAndUserId(jobId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Transfer job not found: " + jobId));
    }

    private int countTransferredBefore(List<TransferResultEntity> results, int positionIndex) {
        int count = 0;
        for (TransferResultEntity r : results) {
            if (r.getPositionIndex() < positionIndex && r.getStatus() == TransferItemStatus.TRANSFERRED) {
                count++;
            }
        }
        return count;
    }

    private NormalizedTrackQuery toTrackQuery(TrackEntity track, String customQueryOverride) {
        List<String> additional = (track.getAdditionalArtists() == null || track.getAdditionalArtists().isBlank())
                ? List.of()
                : Arrays.stream(track.getAdditionalArtists().split(","))
                        .map(String::trim)
                        .filter(s -> !s.isBlank())
                        .toList();
        return new NormalizedTrackQuery(
                track.getTitle(),
                track.getPrimaryArtist(),
                additional,
                track.getAlbumName(),
                track.getDurationMs(),
                track.getExplicit(),
                track.getDetectedVersion(),
                customQueryOverride,
                track.getSourceTrackId()
        );
    }

    private String buildCacheKey(TrackEntity track) {
        return normalizer.normalizeTitleForComparison(track.getTitle())
                + "::"
                + normalizer.normalizeText(track.getPrimaryArtist())
                + "::"
                + track.getDetectedVersion().name()
                + "::"
                + (track.getDurationMs() / 1000);
    }

    private TransferDtos.TransferJobResponse toJobResponse(TransferJobEntity job) {
        return new TransferDtos.TransferJobResponse(
                job.getId(),
                job.getSourcePlatform(),
                job.getDestinationPlatform(),
                job.getSourcePlaylistId(),
                job.getSourcePlaylistName(),
                job.getSourcePlaylistImageUrl(),
                job.getDestinationPlaylistId(),
                job.getDestinationPlaylistUrl(),
                job.isDestinationPublic(),
                job.getStatus(),
                job.getCurrentStage(),
                job.getCurrentTrackName(),
                job.getProcessedTracks(),
                job.getTotalTracks(),
                job.getHighConfidenceCount(),
                job.getManualRequiredCount(),
                job.getUnmatchedCount(),
                job.getSuccessfulTracks(),
                job.getFailedTracks(),
                job.getSkippedTracks(),
                job.getErrorMessage(),
                job.getCreatedAt(),
                job.getCompletedAt()
        );
    }

    private TransferDtos.TrackMatchDto toTrackMatchDto(TrackMatchEntity m) {
        TrackEntity t = m.getTrack();
        return new TransferDtos.TrackMatchDto(
                m.getId(),
                m.getPositionIndex(),
                t.getSourceTrackId(),
                t.getTitle(),
                t.getPrimaryArtist(),
                t.getAdditionalArtists(),
                t.getAlbumName(),
                t.getDurationMs(),
                t.getExplicit(),
                m.isPlayableSource(),
                m.getSourceUnavailableReason(),
                m.getMatchStatus(),
                m.getConfidenceScore(),
                m.getSelectedDestinationTrackId(),
                m.getSelectedDestinationTitle(),
                m.getSelectedDestinationArtist(),
                m.getSelectedDestinationAlbum(),
                m.getSelectedDestinationDurationMs(),
                m.getSelectedChannelTitle(),
                m.isSelectedArtTrack(),
                persistence.deserializeCandidates(m.getCandidatesJson())
        );
    }

    private String csvEscape(String value) {
        if (value == null) {
            return "";
        }
        String escaped = value.replace("\"", "\"\"");
        return "\"" + escaped + "\"";
    }
}
