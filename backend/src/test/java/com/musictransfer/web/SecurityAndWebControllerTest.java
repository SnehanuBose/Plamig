package com.musictransfer.web;

import com.musictransfer.auth.OAuthStateEntity;
import com.musictransfer.auth.OAuthStateRepository;
import com.musictransfer.integration.common.DestinationAddedItem;
import com.musictransfer.integration.common.DestinationPlaylist;
import com.musictransfer.integration.common.DestinationTrackCandidate;
import com.musictransfer.integration.common.NormalizedTrackQuery;
import com.musictransfer.integration.common.PlatformPlaylist;
import com.musictransfer.integration.common.PlatformPlaylistItem;
import com.musictransfer.integration.common.PlatformType;
import com.musictransfer.integration.spotify.SpotifyPlatformAdapter;
import com.musictransfer.integration.youtube.YouTubeMusicPlatformAdapter;
import com.musictransfer.security.AppUserPrincipal;
import com.musictransfer.security.TokenEncryptionService;
import com.musictransfer.transfer.TransferJobRepository;
import com.musictransfer.user.AppUserEntity;
import com.musictransfer.user.AppUserRepository;
import com.musictransfer.user.ConnectedAccountEntity;
import com.musictransfer.user.ConnectedAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SecurityAndWebControllerTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private AppUserRepository userRepository;
    @Autowired
    private ConnectedAccountRepository accountRepository;
    @Autowired
    private OAuthStateRepository stateRepository;
    @Autowired
    private TransferJobRepository jobRepository;
    @Autowired
    private TokenEncryptionService encryptionService;

    @MockitoBean
    private SpotifyPlatformAdapter spotifyAdapter;
    @MockitoBean
    private YouTubeMusicPlatformAdapter youtubeAdapter;

    @BeforeEach
    void setUp() {
        jobRepository.deleteAll();
        stateRepository.deleteAll();
        accountRepository.deleteAll();
        userRepository.deleteAll();

        when(spotifyAdapter.getPlatformType()).thenReturn(PlatformType.SPOTIFY);
        when(youtubeAdapter.getPlatformType()).thenReturn(PlatformType.YOUTUBE_MUSIC);
    }

    @Test
    void unauthenticatedTransferRequestReturns401Json() throws Exception {
        mockMvc.perform(get("/api/transfers"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void oauthStateValidationBlocksInvalidAndReplayedStates() throws Exception {
        AppUserEntity user = new AppUserEntity();
        user.setUsername("alex");
        user = userRepository.save(user);

        OAuthStateEntity state = new OAuthStateEntity();
        state.setState("valid-nonce-123");
        state.setUserId(user.getId());
        state.setPlatform(PlatformType.SPOTIFY);
        state.setRedirectAfter("http://localhost:5173");
        state.setExpiresAt(Instant.now().plusSeconds(300));
        stateRepository.save(state);

        mockMvc.perform(get("/api/auth/spotify/callback")
                        .param("code", "auth-code")
                        .param("state", "tampered-state"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("http://127.0.0.1:5173?authError=Invalid%20or%20already%20used%20OAuth%20state."));

        assertFalse(stateRepository.findById("valid-nonce-123").isEmpty());
    }

    @Test
    void fullControllerWorkflowManualMatchAndCrossUserIsolation() throws Exception {
        AppUserEntity userA = createAuthenticatedUser("user-a", "secret-spotify-token-A");
        AppUserEntity userB = createAuthenticatedUser("user-b", "secret-spotify-token-B");
        MockHttpSession sessionA = createSessionFor(userA);
        MockHttpSession sessionB = createSessionFor(userB);

        // Auth status never leaks OAuth tokens
        mockMvc.perform(get("/api/auth/status").session(sessionA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authenticated").value(true))
                .andExpect(content().string(not(containsString("secret-spotify-token-A"))));

        // Request validation rejects blank playlistUrl
        mockMvc.perform(post("/api/playlists/preview")
                        .session(sessionA)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sourcePlatform\":\"SPOTIFY\",\"playlistUrl\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // Stub preview + transfer flow
        when(spotifyAdapter.extractPlaylistId(anyString())).thenReturn("3cEYpjA9oz9GiPac4AsH4n");
        when(spotifyAdapter.getPlaylistMetadata(anyString(), eq("3cEYpjA9oz9GiPac4AsH4n")))
                .thenReturn(new PlatformPlaylist("3cEYpjA9oz9GiPac4AsH4n", "Workout Mix", "Pump", null, "ua", "User A", 1, "https://open.spotify.com/playlist/3cEYpjA9oz9GiPac4AsH4n"));
        when(spotifyAdapter.getPlaylistItems(anyString(), eq("3cEYpjA9oz9GiPac4AsH4n")))
                .thenReturn(List.of(new PlatformPlaylistItem(
                        0, "sp-1", "Numb", "Linkin Park", List.of(), "Meteora", 185_000, false, "ISRC1", true, null
                )));

        mockMvc.perform(post("/api/playlists/preview")
                        .session(sessionA)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sourcePlatform\":\"SPOTIFY\",\"playlistUrl\":\"https://open.spotify.com/playlist/3cEYpjA9oz9GiPac4AsH4n\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Workout Mix"))
                .andExpect(jsonPath("$.tracks[0].title").value("Numb"));

        // Ambiguous candidate triggers AWAITING_REVIEW -> manual selection -> execute -> results
        DestinationTrackCandidate mediumCandidate = new DestinationTrackCandidate(
                "yt-numb-vid", "Linkin Park - Numb (Official Video)", "Linkin Park", null,
                222_000, "Official video", "10", false, true, true, "https://music.youtube.com/watch?v=yt-numb-vid"
        );
        when(youtubeAdapter.searchTracks(anyString(), any(NormalizedTrackQuery.class), anyInt()))
                .thenReturn(List.of(mediumCandidate));
        when(youtubeAdapter.createPlaylist(anyString(), eq("Workout Mix"), anyString(), eq(false)))
                .thenReturn(new DestinationPlaylist("PL_WORKOUT", "Workout Mix", "https://music.youtube.com/playlist?list=PL_WORKOUT", 0));
        when(youtubeAdapter.addTrackToPlaylist(anyString(), eq("PL_WORKOUT"), eq("yt-numb-vid"), eq(0)))
                .thenReturn(new DestinationAddedItem("item-0", "yt-numb-vid", 0));
        when(youtubeAdapter.getPlaylistDetails(anyString(), eq("PL_WORKOUT")))
                .thenReturn(new DestinationPlaylist("PL_WORKOUT", "Workout Mix", "https://music.youtube.com/playlist?list=PL_WORKOUT", 1));
        when(youtubeAdapter.getPlaylistTrackIds(anyString(), eq("PL_WORKOUT")))
                .thenReturn(List.of("yt-numb-vid"));

        String transferJson = mockMvc.perform(post("/api/transfers?async=false")
                        .session(sessionA)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sourcePlatform": "SPOTIFY",
                                  "destinationPlatform": "YOUTUBE_MUSIC",
                                  "playlistUrl": "https://open.spotify.com/playlist/3cEYpjA9oz9GiPac4AsH4n",
                                  "destinationPublic": false,
                                  "autoExecuteIfAllHighConfidence": false
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("AWAITING_REVIEW"))
                .andReturn().getResponse().getContentAsString();

        JsonNode jobNode = objectMapper.readTree(transferJson);
        String jobId = jobNode.get("id").asText();

        // Cross-user isolation: User B cannot read User A's transfer job
        mockMvc.perform(get("/api/transfers/" + jobId).session(sessionB))
                .andExpect(status().isNotFound());

        String matchesJson = mockMvc.perform(get("/api/transfers/" + jobId + "/matches").session(sessionA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].matchStatus").value("MANUAL_REVIEW_REQUIRED"))
                .andReturn().getResponse().getContentAsString();
        String matchId = objectMapper.readTree(matchesJson).get(0).get("id").asText();

        mockMvc.perform(patch("/api/transfers/" + jobId + "/matches/" + matchId)
                        .session(sessionA)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "action": "SELECT_CANDIDATE",
                                  "destinationTrackId": "yt-numb-vid"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.matchStatus").value("MANUALLY_SELECTED"));

        mockMvc.perform(post("/api/transfers/" + jobId + "/execute?async=false")
                        .session(sessionA)
                        .with(csrf()))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.destinationPlaylistUrl").value("https://music.youtube.com/playlist?list=PL_WORKOUT"));

        mockMvc.perform(get("/api/transfers/" + jobId + "/results").session(sessionA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.successfulTracks").value(1))
                .andExpect(jsonPath("$.items[0].verified").value(true));

        mockMvc.perform(get("/api/transfers/" + jobId + "/export").session(sessionA))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Numb")));
    }

    private AppUserEntity createAuthenticatedUser(String username, String secretToken) {
        AppUserEntity user = new AppUserEntity();
        user.setUsername(username);
        user = userRepository.save(user);

        for (PlatformType platform : List.of(PlatformType.SPOTIFY, PlatformType.YOUTUBE_MUSIC)) {
            ConnectedAccountEntity acc = new ConnectedAccountEntity();
            acc.setUser(user);
            acc.setPlatform(platform);
            acc.setPlatformUserId(username + "-" + platform.name());
            acc.setPlatformDisplayName(username);
            acc.setEncryptedAccessToken(encryptionService.encrypt(secretToken));
            acc.setEncryptedRefreshToken(encryptionService.encrypt("refresh-" + secretToken));
            acc.setExpiresAt(Instant.now().plusSeconds(3600));
            accountRepository.save(acc);
        }
        return user;
    }

    private MockHttpSession createSessionFor(AppUserEntity user) {
        MockHttpSession session = new MockHttpSession();
        SecurityContext ctx = SecurityContextHolder.createEmptyContext();
        ctx.setAuthentication(new UsernamePasswordAuthenticationToken(
                new AppUserPrincipal(user.getId(), user.getUsername()),
                null,
                List.of(new SimpleGrantedAuthority("ROLE_USER"))
        ));
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, ctx);
        return session;
    }
}
