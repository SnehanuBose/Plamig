package com.musictransfer.transfer;

import com.musictransfer.exception.BadRequestException;
import com.musictransfer.exception.PlatformApiException;
import com.musictransfer.integration.common.DestinationAddedItem;
import com.musictransfer.integration.common.DestinationPlaylist;
import com.musictransfer.integration.common.DestinationTrackCandidate;
import com.musictransfer.integration.common.NormalizedTrackQuery;
import com.musictransfer.integration.common.PlatformPlaylist;
import com.musictransfer.integration.common.PlatformPlaylistItem;
import com.musictransfer.integration.common.PlatformType;
import com.musictransfer.integration.spotify.SpotifyPlatformAdapter;
import com.musictransfer.integration.youtube.YouTubeMusicPlatformAdapter;
import com.musictransfer.matching.MatchStatus;
import com.musictransfer.security.AppUserPrincipal;
import com.musictransfer.security.TokenEncryptionService;
import com.musictransfer.track.DestinationSearchCacheRepository;
import com.musictransfer.track.TrackRepository;
import com.musictransfer.user.AppUserEntity;
import com.musictransfer.user.AppUserRepository;
import com.musictransfer.user.ConnectedAccountEntity;
import com.musictransfer.user.ConnectedAccountRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
class TransferOrchestratorIntegrationTest {

    @Autowired
    private TransferOrchestratorService orchestrator;
    @Autowired
    private TransferJobRepository jobRepository;
    @Autowired
    private AppUserRepository userRepository;
    @Autowired
    private ConnectedAccountRepository accountRepository;
    @Autowired
    private DestinationSearchCacheRepository cacheRepository;
    @Autowired
    private TrackRepository trackRepository;
    @Autowired
    private TokenEncryptionService encryptionService;

    @MockitoBean
    private SpotifyPlatformAdapter spotifyAdapter;
    @MockitoBean
    private YouTubeMusicPlatformAdapter youtubeAdapter;

    private UUID userId;

    @BeforeEach
    void setUp() {
        cacheRepository.deleteAll();
        jobRepository.deleteAll();
        trackRepository.deleteAll();
        accountRepository.deleteAll();
        userRepository.deleteAll();

        when(spotifyAdapter.getPlatformType()).thenReturn(PlatformType.SPOTIFY);
        when(youtubeAdapter.getPlatformType()).thenReturn(PlatformType.YOUTUBE_MUSIC);
        when(spotifyAdapter.extractPlaylistId(anyString())).thenReturn("playlist123");

        AppUserEntity user = new AppUserEntity();
        user.setUsername("tester");
        user = userRepository.save(user);
        userId = user.getId();

        saveAccount(user, PlatformType.SPOTIFY, "sp-token");
        saveAccount(user, PlatformType.YOUTUBE_MUSIC, "yt-token");

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        new AppUserPrincipal(userId, "tester"),
                        null,
                        List.of(new SimpleGrantedAuthority("ROLE_USER"))
                )
        );
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void emptyPlaylistIsRejectedCleanly() {
        when(spotifyAdapter.getPlaylistMetadata(anyString(), eq("playlist123")))
                .thenReturn(new PlatformPlaylist("playlist123", "Empty Mix", null, null, "u1", "Alex", 0, null));
        when(spotifyAdapter.getPlaylistItems(anyString(), eq("playlist123")))
                .thenReturn(List.of());

        BadRequestException ex = assertThrows(BadRequestException.class, () -> orchestrator.createTransferJob(
                new TransferDtos.StartTransferRequest(
                        PlatformType.SPOTIFY, PlatformType.YOUTUBE_MUSIC,
                        "https://open.spotify.com/playlist/playlist123", false, false
                )
        ));
        assertEquals("EMPTY_PLAYLIST", ex.getCode());
    }

    @Test
    void duplicateSongsPreservedInOrderAndSearchCallDeduplicated() {
        PlatformPlaylistItem trackA0 = new PlatformPlaylistItem(
                0, "sp-track-a", "Sunset", "The Midnight", List.of(), "Endless Summer", 274_000, false, "ISRC1", true, null
        );
        PlatformPlaylistItem trackB1 = new PlatformPlaylistItem(
                1, "sp-track-b", "Missing Song", "Unknown", List.of(), "None", 200_000, false, null, true, null
        );
        PlatformPlaylistItem trackA2 = new PlatformPlaylistItem(
                2, "sp-track-a", "Sunset", "The Midnight", List.of(), "Endless Summer", 274_000, false, "ISRC1", true, null
        );

        when(spotifyAdapter.getPlaylistMetadata(anyString(), eq("playlist123")))
                .thenReturn(new PlatformPlaylist("playlist123", "Synthwave Favorites", null, null, "u1", "Alex", 3, null));
        when(spotifyAdapter.getPlaylistItems(anyString(), eq("playlist123")))
                .thenReturn(List.of(trackA0, trackB1, trackA2));

        DestinationTrackCandidate ytSunset = new DestinationTrackCandidate(
                "yt-sunset", "Sunset", "The Midnight", "Endless Summer", 274_000,
                "Provided to YouTube Endless Summer", "10", true, true, true, "https://music.youtube.com/watch?v=yt-sunset"
        );
        when(youtubeAdapter.searchTracks(anyString(), any(NormalizedTrackQuery.class), anyInt()))
                .thenAnswer(inv -> {
                    NormalizedTrackQuery q = inv.getArgument(1);
                    return q.title().equals("Sunset") ? List.of(ytSunset) : List.of();
                });

        when(youtubeAdapter.createPlaylist(anyString(), eq("Synthwave Favorites"), anyString(), eq(false)))
                .thenReturn(new DestinationPlaylist("PL_SYNTH", "Synthwave Favorites", "https://music.youtube.com/playlist?list=PL_SYNTH", 0));
        when(youtubeAdapter.addTrackToPlaylist(anyString(), eq("PL_SYNTH"), eq("yt-sunset"), anyInt()))
                .thenAnswer(inv -> new DestinationAddedItem("item-" + inv.getArgument(3), "yt-sunset", inv.getArgument(3)));
        when(youtubeAdapter.getPlaylistDetails(anyString(), eq("PL_SYNTH")))
                .thenReturn(new DestinationPlaylist("PL_SYNTH", "Synthwave Favorites", "https://music.youtube.com/playlist?list=PL_SYNTH", 2));
        when(youtubeAdapter.getPlaylistTrackIds(anyString(), eq("PL_SYNTH")))
                .thenReturn(List.of("yt-sunset", "yt-sunset"));

        TransferJobEntity job = orchestrator.createTransferJob(
                new TransferDtos.StartTransferRequest(
                        PlatformType.SPOTIFY, PlatformType.YOUTUBE_MUSIC,
                        "https://open.spotify.com/playlist/playlist123", false, false
                )
        );
        orchestrator.processMatching(job.getId(), false);

        // Search called only twice (once for Sunset despite appearing twice, once for Missing Song).
        verify(youtubeAdapter, times(2)).searchTracks(anyString(), any(NormalizedTrackQuery.class), anyInt());

        List<TransferDtos.TrackMatchDto> matches = orchestrator.getTransferMatches(job.getId());
        assertEquals(3, matches.size());
        assertEquals(MatchStatus.AUTO_MATCHED, matches.get(0).matchStatus());
        assertEquals(MatchStatus.UNMATCHED, matches.get(1).matchStatus());
        assertEquals(MatchStatus.AUTO_MATCHED, matches.get(2).matchStatus());

        orchestrator.executeTransfer(job.getId());

        TransferDtos.TransferResultsResponse results = orchestrator.getTransferResults(job.getId());
        assertEquals(TransferStatus.COMPLETED, results.status());
        assertEquals(2, results.successfulTracks());
        assertEquals(1, results.unmatchedTracks());
        assertEquals("https://music.youtube.com/playlist?list=PL_SYNTH", results.destinationPlaylistUrl());
        assertTrue(results.items().get(0).verified());
        assertEquals(TransferItemStatus.UNMATCHED, results.items().get(1).status());
        assertTrue(results.items().get(2).verified());
        verify(youtubeAdapter, times(2)).addTrackToPlaylist(anyString(), eq("PL_SYNTH"), eq("yt-sunset"), anyInt());
    }

    @Test
    void partialFailureThenRetryPreventsDuplicatePlaylistAndDuplicateTrackAdditions() {
        PlatformPlaylistItem t0 = new PlatformPlaylistItem(0, "sp0", "Song One", "Artist A", List.of(), "Alb", 180_000, false, null, true, null);
        PlatformPlaylistItem t1 = new PlatformPlaylistItem(1, "sp1", "Song Two", "Artist B", List.of(), "Alb", 190_000, false, null, true, null);
        PlatformPlaylistItem t2 = new PlatformPlaylistItem(2, "sp2", "Song Three", "Artist C", List.of(), "Alb", 200_000, false, null, true, null);

        when(spotifyAdapter.getPlaylistMetadata(anyString(), eq("playlist123")))
                .thenReturn(new PlatformPlaylist("playlist123", "Retry Mix", null, null, "u1", "Alex", 3, null));
        when(spotifyAdapter.getPlaylistItems(anyString(), eq("playlist123")))
                .thenReturn(List.of(t0, t1, t2));

        when(youtubeAdapter.searchTracks(anyString(), any(NormalizedTrackQuery.class), anyInt()))
                .thenAnswer(inv -> {
                    NormalizedTrackQuery q = inv.getArgument(1);
                    String id = switch (q.title()) {
                        case "Song One" -> "yt0";
                        case "Song Two" -> "yt1";
                        default -> "yt2";
                    };
                    return List.of(new DestinationTrackCandidate(
                            id, q.title(), q.primaryArtist(), "Alb", q.durationMs(), "Provided to YouTube Alb",
                            "10", true, true, true, "https://music.youtube.com/watch?v=" + id
                    ));
                });

        when(youtubeAdapter.createPlaylist(anyString(), eq("Retry Mix"), anyString(), anyBoolean()))
                .thenReturn(new DestinationPlaylist("PL_RETRY", "Retry Mix", "https://music.youtube.com/playlist?list=PL_RETRY", 0));

        // First execution: yt1 fails with 500, yt0 and yt2 succeed.
        when(youtubeAdapter.addTrackToPlaylist(anyString(), eq("PL_RETRY"), eq("yt0"), anyInt()))
                .thenReturn(new DestinationAddedItem("item0", "yt0", 0));
        when(youtubeAdapter.addTrackToPlaylist(anyString(), eq("PL_RETRY"), eq("yt1"), anyInt()))
                .thenThrow(new PlatformApiException(PlatformType.YOUTUBE_MUSIC, 500, "YT_500", "Transient failure", false))
                .thenReturn(new DestinationAddedItem("item1", "yt1", 1));
        when(youtubeAdapter.addTrackToPlaylist(anyString(), eq("PL_RETRY"), eq("yt2"), anyInt()))
                .thenReturn(new DestinationAddedItem("item2", "yt2", 1));

        when(youtubeAdapter.getPlaylistDetails(anyString(), eq("PL_RETRY")))
                .thenReturn(new DestinationPlaylist("PL_RETRY", "Retry Mix", "https://music.youtube.com/playlist?list=PL_RETRY", 2))
                .thenReturn(new DestinationPlaylist("PL_RETRY", "Retry Mix", "https://music.youtube.com/playlist?list=PL_RETRY", 3));
        when(youtubeAdapter.getPlaylistTrackIds(anyString(), eq("PL_RETRY")))
                .thenReturn(List.of("yt0", "yt2"))
                .thenReturn(List.of("yt0", "yt1", "yt2"));

        TransferJobEntity job = orchestrator.createTransferJob(
                new TransferDtos.StartTransferRequest(
                        PlatformType.SPOTIFY, PlatformType.YOUTUBE_MUSIC,
                        "https://open.spotify.com/playlist/playlist123", false, true
                )
        );
        orchestrator.processMatching(job.getId(), true);

        TransferDtos.TransferResultsResponse firstRun = orchestrator.getTransferResults(job.getId());
        assertEquals(TransferStatus.COMPLETED_WITH_PARTIAL_FAILURES, firstRun.status());
        assertEquals(2, firstRun.successfulTracks());
        assertEquals(1, firstRun.failedTracks());
        assertEquals(TransferItemStatus.FAILED, firstRun.items().get(1).status());

        // Retry execution!
        orchestrator.executeTransfer(job.getId());

        TransferDtos.TransferResultsResponse retryRun = orchestrator.getTransferResults(job.getId());
        assertEquals(TransferStatus.COMPLETED, retryRun.status());
        assertEquals(3, retryRun.successfulTracks());
        assertEquals(0, retryRun.failedTracks());
        assertTrue(retryRun.items().stream().allMatch(TransferDtos.TransferResultItemDto::verified));

        // Duplicate playlist prevention: createPlaylist called strictly ONCE across both runs.
        verify(youtubeAdapter, times(1)).createPlaylist(anyString(), anyString(), anyString(), anyBoolean());
        // Duplicate track prevention: yt0 and yt2 inserted strictly ONCE; yt1 retried once.
        verify(youtubeAdapter, times(1)).addTrackToPlaylist(anyString(), eq("PL_RETRY"), eq("yt0"), anyInt());
        verify(youtubeAdapter, times(1)).addTrackToPlaylist(anyString(), eq("PL_RETRY"), eq("yt2"), anyInt());
        verify(youtubeAdapter, times(2)).addTrackToPlaylist(anyString(), eq("PL_RETRY"), eq("yt1"), anyInt());
    }

    @Test
    void destinationVerificationDetectsMissingItemBeforeMarkingCompleted() {
        PlatformPlaylistItem t0 = new PlatformPlaylistItem(0, "sp0", "Track Alpha", "Artist A", List.of(), "Alb", 180_000, false, null, true, null);
        when(spotifyAdapter.getPlaylistMetadata(anyString(), eq("playlist123")))
                .thenReturn(new PlatformPlaylist("playlist123", "Verify Mix", null, null, "u1", "Alex", 1, null));
        when(spotifyAdapter.getPlaylistItems(anyString(), eq("playlist123")))
                .thenReturn(List.of(t0));

        when(youtubeAdapter.searchTracks(anyString(), any(NormalizedTrackQuery.class), anyInt()))
                .thenReturn(List.of(new DestinationTrackCandidate(
                        "yt-alpha", "Track Alpha", "Artist A", "Alb", 180_000, "Provided to YouTube Alb",
                        "10", true, true, true, "url"
                )));
        when(youtubeAdapter.createPlaylist(anyString(), eq("Verify Mix"), anyString(), eq(false)))
                .thenReturn(new DestinationPlaylist("PL_VERIFY", "Verify Mix", "https://music.youtube.com/playlist?list=PL_VERIFY", 0));
        when(youtubeAdapter.addTrackToPlaylist(anyString(), eq("PL_VERIFY"), eq("yt-alpha"), eq(0)))
                .thenReturn(new DestinationAddedItem("item0", "yt-alpha", 0));
        when(youtubeAdapter.getPlaylistDetails(anyString(), eq("PL_VERIFY")))
                .thenReturn(new DestinationPlaylist("PL_VERIFY", "Verify Mix", "https://music.youtube.com/playlist?list=PL_VERIFY", 0));
        // Simulate YouTube playlist silently dropping the item before verification!
        when(youtubeAdapter.getPlaylistTrackIds(anyString(), eq("PL_VERIFY")))
                .thenReturn(List.of());

        TransferJobEntity job = orchestrator.createTransferJob(
                new TransferDtos.StartTransferRequest(
                        PlatformType.SPOTIFY, PlatformType.YOUTUBE_MUSIC,
                        "https://open.spotify.com/playlist/playlist123", false, true
                )
        );
        orchestrator.processMatching(job.getId(), true);

        TransferDtos.TransferResultsResponse results = orchestrator.getTransferResults(job.getId());
        assertEquals(TransferStatus.COMPLETED_WITH_PARTIAL_FAILURES, results.status());
        assertEquals(0, results.successfulTracks());
        assertEquals(1, results.failedTracks());
        assertFalse(results.items().get(0).verified());
        assertTrue(results.items().get(0).errorMessage().contains("verification"));
    }

    private void saveAccount(AppUserEntity user, PlatformType platform, String token) {
        ConnectedAccountEntity account = new ConnectedAccountEntity();
        account.setUser(user);
        account.setPlatform(platform);
        account.setPlatformUserId(platform.name() + "-user");
        account.setPlatformDisplayName("Alex");
        account.setEncryptedAccessToken(encryptionService.encrypt(token));
        account.setEncryptedRefreshToken(encryptionService.encrypt("refresh-" + token));
        account.setExpiresAt(Instant.now().plusSeconds(3600));
        accountRepository.save(account);
    }
}
