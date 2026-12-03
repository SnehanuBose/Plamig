package com.musictransfer.transfer;

import com.musictransfer.exception.ResourceNotFoundException;
import com.musictransfer.integration.common.PlatformPlaylist;
import com.musictransfer.integration.common.PlatformPlaylistItem;
import com.musictransfer.integration.common.PlatformType;
import com.musictransfer.matching.MatchStatus;
import com.musictransfer.matching.ScoredCandidate;
import com.musictransfer.matching.TrackMatchEntity;
import com.musictransfer.matching.TrackMatchRepository;
import com.musictransfer.matching.TrackMetadataNormalizer;
import com.musictransfer.track.DestinationSearchCacheEntity;
import com.musictransfer.track.DestinationSearchCacheRepository;
import com.musictransfer.track.TrackEntity;
import com.musictransfer.track.TrackRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Isolated transactional persistence helper so background and retryable orchestrator steps commit checkpoints cleanly.
 */
@Service
public class TransferPersistenceHelper {

    private final TransferJobRepository jobRepository;
    private final TrackRepository trackRepository;
    private final TrackMatchRepository matchRepository;
    private final TransferResultRepository resultRepository;
    private final DestinationSearchCacheRepository cacheRepository;
    private final TrackMetadataNormalizer normalizer;
    private final ObjectMapper objectMapper;

    public TransferPersistenceHelper(
            TransferJobRepository jobRepository,
            TrackRepository trackRepository,
            TrackMatchRepository matchRepository,
            TransferResultRepository resultRepository,
            DestinationSearchCacheRepository cacheRepository,
            TrackMetadataNormalizer normalizer,
            ObjectMapper objectMapper
    ) {
        this.jobRepository = jobRepository;
        this.trackRepository = trackRepository;
        this.matchRepository = matchRepository;
        this.resultRepository = resultRepository;
        this.cacheRepository = cacheRepository;
        this.normalizer = normalizer;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public TransferJobEntity createJobWithTracks(
            UUID userId,
            PlatformType sourcePlatform,
            PlatformType destinationPlatform,
            PlatformPlaylist playlist,
            List<PlatformPlaylistItem> items,
            boolean destinationPublic
    ) {
        TransferJobEntity job = new TransferJobEntity();
        job.setUserId(userId);
        job.setSourcePlatform(sourcePlatform);
        job.setDestinationPlatform(destinationPlatform);
        job.setSourcePlaylistId(playlist.playlistId());
        job.setSourcePlaylistName(playlist.name());
        job.setSourcePlaylistImageUrl(playlist.imageUrl());
        job.setDestinationPublic(destinationPublic);
        job.setStatus(TransferStatus.CREATED);
        job.setCurrentStage("INITIALIZED");
        job.setTotalTracks(items.size());
        TransferJobEntity savedJob = jobRepository.save(job);

        Map<String, TrackEntity> sessionTrackCache = new HashMap<>();
        for (PlatformPlaylistItem item : items) {
            TrackEntity track = sessionTrackCache.get(item.sourceTrackId());
            if (track == null) {
                track = trackRepository.findBySourcePlatformAndSourceTrackId(sourcePlatform, item.sourceTrackId())
                        .orElseGet(() -> createTrackEntity(sourcePlatform, item));
                sessionTrackCache.put(item.sourceTrackId(), track);
            }

            TrackMatchEntity match = new TrackMatchEntity();
            match.setTransferJobId(savedJob.getId());
            match.setTrack(track);
            match.setPositionIndex(item.positionIndex());
            match.setPlayableSource(item.playable());
            match.setSourceUnavailableReason(item.unavailableReason());
            match.setConfidenceScore(0.0);
            match.setMatchStatus(item.playable() ? MatchStatus.UNMATCHED : MatchStatus.UNAVAILABLE_SOURCE);
            matchRepository.save(match);
        }
        return savedJob;
    }

    @Transactional
    public void updateProgress(
            UUID jobId,
            TransferStatus status,
            String stage,
            String currentTrackName,
            int processedTracks
    ) {
        TransferJobEntity job = requireJob(jobId);
        job.setStatus(status);
        job.setCurrentStage(stage);
        job.setCurrentTrackName(currentTrackName);
        job.setProcessedTracks(processedTracks);
        jobRepository.save(job);
    }

    @Transactional
    public void saveTrackMatchEvaluation(
            UUID matchId,
            MatchStatus status,
            double confidenceScore,
            ScoredCandidate selected,
            List<ScoredCandidate> candidates
    ) {
        TrackMatchEntity match = matchRepository.findById(matchId)
                .orElseThrow(() -> new ResourceNotFoundException("Track match not found: " + matchId));
        match.setMatchStatus(status);
        match.setConfidenceScore(confidenceScore);
        if (selected != null) {
            match.setSelectedDestinationTrackId(selected.destinationTrackId());
            match.setSelectedDestinationTitle(selected.title());
            match.setSelectedDestinationArtist(selected.artistOrChannel());
            match.setSelectedDestinationAlbum(selected.albumHint());
            match.setSelectedDestinationDurationMs(selected.durationMs());
            match.setSelectedChannelTitle(selected.artistOrChannel());
            match.setSelectedArtTrack(selected.artTrack());
        } else {
            match.setSelectedDestinationTrackId(null);
            match.setSelectedDestinationTitle(null);
            match.setSelectedDestinationArtist(null);
            match.setSelectedDestinationAlbum(null);
            match.setSelectedDestinationDurationMs(null);
            match.setSelectedChannelTitle(null);
            match.setSelectedArtTrack(false);
        }
        match.setCandidatesJson(serializeCandidates(candidates));
        matchRepository.save(match);
    }

    @Transactional
    public void refreshMatchSummaryCounts(UUID jobId, TransferStatus nextStatus, String stage, String errorMessage) {
        TransferJobEntity job = requireJob(jobId);
        List<TrackMatchEntity> matches = matchRepository.findByTransferJobIdOrderByPositionIndexAsc(jobId);

        int high = 0;
        int manual = 0;
        int unmatched = 0;
        int skipped = 0;
        for (TrackMatchEntity m : matches) {
            switch (m.getMatchStatus()) {
                case AUTO_MATCHED, MANUALLY_SELECTED -> high++;
                case MANUAL_REVIEW_REQUIRED -> manual++;
                case UNMATCHED, UNAVAILABLE_SOURCE -> unmatched++;
                case SKIPPED -> skipped++;
            }
        }

        job.setHighConfidenceCount(high);
        job.setManualRequiredCount(manual);
        job.setUnmatchedCount(unmatched);
        job.setSkippedTracks(skipped);
        job.setProcessedTracks(matches.size());
        job.setCurrentTrackName(null);
        job.setStatus(nextStatus);
        job.setCurrentStage(stage);
        job.setErrorMessage(errorMessage);
        jobRepository.save(job);
    }

    @Transactional
    public void saveDestinationPlaylist(UUID jobId, String playlistId, String playlistUrl) {
        TransferJobEntity job = requireJob(jobId);
        job.setDestinationPlaylistId(playlistId);
        job.setDestinationPlaylistUrl(playlistUrl);
        jobRepository.save(job);
    }

    @Transactional
    public TransferResultEntity getOrCreateResult(UUID jobId, TrackMatchEntity match) {
        return resultRepository.findByTrackMatchId(match.getId())
                .orElseGet(() -> {
                    TransferResultEntity r = new TransferResultEntity();
                    r.setTransferJobId(jobId);
                    r.setTrackMatch(match);
                    r.setTrack(match.getTrack());
                    r.setPositionIndex(match.getPositionIndex());
                    r.setStatus(TransferItemStatus.PENDING);
                    return resultRepository.save(r);
                });
    }

    @Transactional
    public void saveResultState(
            UUID resultId,
            String destinationTrackId,
            String destinationItemId,
            TransferItemStatus status,
            int attemptCount,
            boolean verified,
            String errorMessage
    ) {
        TransferResultEntity result = resultRepository.findById(resultId)
                .orElseThrow(() -> new ResourceNotFoundException("Transfer result not found: " + resultId));
        result.setDestinationTrackId(destinationTrackId);
        result.setDestinationPlaylistItemId(destinationItemId);
        result.setStatus(status);
        result.setAttemptCount(attemptCount);
        result.setVerified(verified);
        result.setErrorMessage(errorMessage);
        resultRepository.save(result);
    }

    @Transactional
    public void finalizeTransferCounts(UUID jobId, TransferStatus status, String stage, String errorMessage) {
        TransferJobEntity job = requireJob(jobId);
        List<TransferResultEntity> results = resultRepository.findByTransferJobIdOrderByPositionIndexAsc(jobId);
        int success = 0;
        int failed = 0;
        int skipped = 0;
        int unmatched = 0;
        for (TransferResultEntity r : results) {
            switch (r.getStatus()) {
                case TRANSFERRED -> success++;
                case FAILED -> failed++;
                case SKIPPED -> skipped++;
                case UNMATCHED -> unmatched++;
                case PENDING -> {
                }
            }
        }
        job.setSuccessfulTracks(success);
        job.setFailedTracks(failed);
        job.setSkippedTracks(skipped);
        job.setUnmatchedCount(unmatched);
        job.setProcessedTracks(results.size());
        job.setCurrentTrackName(null);
        job.setStatus(status);
        job.setCurrentStage(stage);
        job.setErrorMessage(errorMessage);
        if (status == TransferStatus.COMPLETED || status == TransferStatus.COMPLETED_WITH_PARTIAL_FAILURES) {
            job.setCompletedAt(Instant.now());
        }
        jobRepository.save(job);
    }

    @Transactional
    public void markJobFailed(UUID jobId, TransferStatus status, String stage, String errorMessage) {
        TransferJobEntity job = requireJob(jobId);
        job.setStatus(status);
        job.setCurrentStage(stage);
        job.setErrorMessage(errorMessage);
        job.setCurrentTrackName(null);
        jobRepository.save(job);
    }

    @Transactional(readOnly = true)
    public Optional<List<com.musictransfer.integration.common.DestinationTrackCandidate>> findValidCachedCandidates(
            PlatformType platform,
            String queryKey
    ) {
        return cacheRepository.findByDestinationPlatformAndQueryKey(platform, queryKey)
                .filter(entry -> entry.getExpiresAt().isAfter(Instant.now()))
                .map(entry -> objectMapper.readValue(entry.getCandidatesJson(), new TypeReference<>() {
                }));
    }

    @Transactional
    public void saveCachedCandidates(
            PlatformType platform,
            String queryKey,
            List<com.musictransfer.integration.common.DestinationTrackCandidate> candidates,
            int ttlDays
    ) {
        DestinationSearchCacheEntity entity = cacheRepository
                .findByDestinationPlatformAndQueryKey(platform, queryKey)
                .orElseGet(DestinationSearchCacheEntity::new);
        Instant now = Instant.now();
        int boundedTtlDays = Math.min(29, Math.max(1, ttlDays));
        entity.setDestinationPlatform(platform);
        entity.setQueryKey(queryKey);
        entity.setCandidatesJson(objectMapper.writeValueAsString(candidates));
        entity.setCachedAt(now);
        entity.setExpiresAt(now.plusSeconds(boundedTtlDays * 86_400L));
        cacheRepository.save(entity);
    }

    public List<ScoredCandidate> deserializeCandidates(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        return objectMapper.readValue(json, new TypeReference<>() {
        });
    }

    public String serializeCandidates(List<ScoredCandidate> candidates) {
        return objectMapper.writeValueAsString(candidates != null ? candidates : List.of());
    }

    private TrackEntity createTrackEntity(PlatformType sourcePlatform, PlatformPlaylistItem item) {
        TrackEntity track = new TrackEntity();
        track.setSourcePlatform(sourcePlatform);
        track.setSourceTrackId(item.sourceTrackId());
        track.setTitle(item.title());
        track.setPrimaryArtist(item.primaryArtist());
        track.setAdditionalArtists(String.join(", ", item.additionalArtists()));
        track.setAlbumName(item.albumName());
        track.setDurationMs(item.durationMs());
        track.setExplicit(item.explicit());
        track.setIsrc(item.isrc());
        track.setNormalizedTitle(normalizer.normalizeTitleForComparison(item.title()));
        track.setNormalizedArtist(normalizer.normalizeText(item.primaryArtist()));
        track.setDetectedVersion(normalizer.detectPrimaryVersion(item.title(), null));
        return trackRepository.save(track);
    }

    private TransferJobEntity requireJob(UUID jobId) {
        return jobRepository.findById(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Transfer job not found: " + jobId));
    }
}
