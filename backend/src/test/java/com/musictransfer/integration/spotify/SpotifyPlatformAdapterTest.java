package com.musictransfer.integration.spotify;

import com.musictransfer.common.RetryExecutor;
import com.musictransfer.config.AppProperties;
import com.musictransfer.exception.InvalidPlaylistUrlException;
import com.musictransfer.exception.PlatformApiException;
import com.musictransfer.exception.QuotaExceededException;
import com.musictransfer.integration.common.PlatformPlaylist;
import com.musictransfer.integration.common.PlatformPlaylistItem;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.ExpectedCount.times;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class SpotifyPlatformAdapterTest {

    private MockRestServiceServer mockServer;
    private SpotifyPlatformAdapter adapter;

    @BeforeEach
    void setUp() {
        AppProperties props = new AppProperties();
        props.getSpotify().setClientId("test-client");
        props.getSpotify().setClientSecret("test-secret");
        props.getSpotify().setApiBaseUrl("https://api.spotify.com/v1");
        props.getHttp().setInitialBackoffMs(5);
        props.getHttp().setMaxRetries(2);

        RestClient.Builder builder = RestClient.builder();
        mockServer = MockRestServiceServer.bindTo(builder).build();
        adapter = new SpotifyPlatformAdapter(
                props,
                JsonMapper.builder().build(),
                new RetryExecutor(props),
                builder.build()
        );
    }

    @Test
    void invalidPlaylistUrlThrowsException() {
        assertThrows(InvalidPlaylistUrlException.class, () -> adapter.extractPlaylistId(""));
        assertThrows(InvalidPlaylistUrlException.class,
                () -> adapter.extractPlaylistId("https://open.spotify.com/track/3n3Ppam7vgaVa1iaRUc9Lp"));
        assertThrows(InvalidPlaylistUrlException.class,
                () -> adapter.extractPlaylistId("https://example.com/playlist/123"));

        assertEquals("3cEYpjA9oz9GiPac4AsH4n",
                adapter.extractPlaylistId("https://open.spotify.com/playlist/3cEYpjA9oz9GiPac4AsH4n?si=abc"));
        assertEquals("3cEYpjA9oz9GiPac4AsH4n",
                adapter.extractPlaylistId("spotify:playlist:3cEYpjA9oz9GiPac4AsH4n"));
    }

    @Test
    void validSpotifyPlaylistMetadataAndItemsExtractedInOrder() {
        String metadataJson = """
                {
                  "id": "3cEYpjA9oz9GiPac4AsH4n",
                  "name": "My Favourite Songs",
                  "description": "Road trip classics",
                  "images": [{"url": "https://i.scdn.co/image/cover.jpg"}],
                  "external_urls": {"spotify": "https://open.spotify.com/playlist/3cEYpjA9oz9GiPac4AsH4n"},
                  "owner": {"id": "user1", "display_name": "Alex"},
                  "items": {"total": 2}
                }
                """;
        String itemsJson = """
                {
                  "items": [
                    {
                      "is_local": false,
                      "item": {
                        "id": "track1",
                        "type": "track",
                        "name": "Midnight City",
                        "duration_ms": 243960,
                        "explicit": false,
                        "is_playable": true,
                        "external_ids": {"isrc": "FRZ111100010"},
                        "album": {"name": "Hurry Up, We're Dreaming"},
                        "artists": [{"name": "M83"}, {"name": "Anthony Gonzalez"}]
                      }
                    },
                    {
                      "is_local": true,
                      "item": {
                        "id": null,
                        "type": "track",
                        "name": "Local Demo.mp3",
                        "duration_ms": 180000,
                        "artists": [{"name": "Local Artist"}]
                      }
                    }
                  ],
                  "total": 2,
                  "next": null
                }
                """;

        mockServer.expect(requestTo("https://api.spotify.com/v1/playlists/3cEYpjA9oz9GiPac4AsH4n?fields=id,name,description,images,external_urls,owner(id,display_name),items(total),tracks(total)"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer valid-token"))
                .andRespond(withSuccess(metadataJson, MediaType.APPLICATION_JSON));

        mockServer.expect(requestTo("https://api.spotify.com/v1/playlists/3cEYpjA9oz9GiPac4AsH4n/items?limit=50&offset=0&additional_types=track,episode"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(itemsJson, MediaType.APPLICATION_JSON));

        PlatformPlaylist metadata = adapter.getPlaylistMetadata("valid-token", "3cEYpjA9oz9GiPac4AsH4n");
        List<PlatformPlaylistItem> items = adapter.getPlaylistItems("valid-token", "3cEYpjA9oz9GiPac4AsH4n");

        assertEquals("My Favourite Songs", metadata.name());
        assertEquals(2, metadata.totalTracks());
        assertEquals(2, items.size());

        assertEquals("Midnight City", items.get(0).title());
        assertEquals("M83", items.get(0).primaryArtist());
        assertEquals(List.of("Anthony Gonzalez"), items.get(0).additionalArtists());
        assertEquals("FRZ111100010", items.get(0).isrc());
        assertTrue(items.get(0).playable());

        assertFalse(items.get(1).playable());
        assertTrue(items.get(1).unavailableReason().contains("Local"));
        mockServer.verify();
    }

    @Test
    void privateOwnedPlaylistSucceedsWithAuthorizedToken() {
        String privatePlaylistJson = """
                {
                  "items": [
                    {
                      "is_local": false,
                      "item": {
                        "id": "priv1",
                        "type": "track",
                        "name": "Private Gem",
                        "duration_ms": 200000,
                        "explicit": true,
                        "album": {"name": "Vault"},
                        "artists": [{"name": "Artist A"}]
                      }
                    }
                  ],
                  "total": 1,
                  "next": null
                }
                """;

        mockServer.expect(requestTo("https://api.spotify.com/v1/playlists/ownedPrivateId/items?limit=50&offset=0&additional_types=track,episode"))
                .andRespond(withSuccess(privatePlaylistJson, MediaType.APPLICATION_JSON));

        List<PlatformPlaylistItem> items = adapter.getPlaylistItems("user-token", "ownedPrivateId");
        assertEquals(1, items.size());
        assertEquals("Private Gem", items.get(0).title());
        mockServer.verify();
    }

    @Test
    void nonOwnedOrForbiddenPrivatePlaylistReturns403() {
        mockServer.expect(requestTo("https://api.spotify.com/v1/playlists/otherUserPublicId/items?limit=50&offset=0&additional_types=track,episode"))
                .andRespond(withStatus(HttpStatus.FORBIDDEN));

        PlatformApiException ex = assertThrows(PlatformApiException.class,
                () -> adapter.getPlaylistItems("user-token", "otherUserPublicId"));
        assertEquals(403, ex.getHttpStatus());
        mockServer.verify();
    }

    @Test
    void largePlaylistPaginatesBeyond50TracksPreservingOrder() {
        mockServer.expect(requestTo("https://api.spotify.com/v1/playlists/largeList/items?limit=50&offset=0&additional_types=track,episode"))
                .andRespond(withSuccess(buildPageJson(0, 50, 125, "next"), MediaType.APPLICATION_JSON));
        mockServer.expect(requestTo("https://api.spotify.com/v1/playlists/largeList/items?limit=50&offset=50&additional_types=track,episode"))
                .andRespond(withSuccess(buildPageJson(50, 50, 125, "next"), MediaType.APPLICATION_JSON));
        mockServer.expect(requestTo("https://api.spotify.com/v1/playlists/largeList/items?limit=50&offset=100&additional_types=track,episode"))
                .andRespond(withSuccess(buildPageJson(100, 25, 125, null), MediaType.APPLICATION_JSON));

        List<PlatformPlaylistItem> items = adapter.getPlaylistItems("token", "largeList");
        assertEquals(125, items.size());
        for (int i = 0; i < 125; i++) {
            assertEquals(i, items.get(i).positionIndex());
            assertEquals("Track " + i, items.get(i).title());
        }
        mockServer.verify();
    }

    @Test
    void rateLimiting429RetriesAndRecovers() {
        HttpHeaders rateHeaders = new HttpHeaders();
        rateHeaders.set("Retry-After", "0");

        mockServer.expect(requestTo("https://api.spotify.com/v1/me"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).headers(rateHeaders));
        mockServer.expect(requestTo("https://api.spotify.com/v1/me"))
                .andRespond(withSuccess("{\"id\":\"u1\",\"display_name\":\"Alex\"}", MediaType.APPLICATION_JSON));

        assertEquals("Alex", adapter.getCurrentUserProfile("token").displayName());
        mockServer.verify();
    }

    @Test
    void quotaExceeded429FailsFastWithoutRetry() {
        mockServer.expect(times(1), requestTo("https://api.spotify.com/v1/me"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":{\"status\":429,\"message\":\"Too many requests\",\"reason\":\"QUOTA_EXCEEDED\"}}"));

        assertThrows(QuotaExceededException.class, () -> adapter.getCurrentUserProfile("token"));
        mockServer.verify();
    }

    @Test
    void networkTimeoutRetriesAndRecovers() {
        mockServer.expect(requestTo("https://api.spotify.com/v1/me"))
                .andRespond(req -> {
                    throw new ResourceAccessException("Read timed out");
                });
        mockServer.expect(requestTo("https://api.spotify.com/v1/me"))
                .andRespond(withSuccess("{\"id\":\"u1\",\"display_name\":\"Recovered\"}", MediaType.APPLICATION_JSON));

        assertEquals("Recovered", adapter.getCurrentUserProfile("token").displayName());
        mockServer.verify();
    }

    private String buildPageJson(int offset, int count, int total, String nextUrl) {
        StringBuilder items = new StringBuilder("[");
        for (int i = 0; i < count; i++) {
            int idx = offset + i;
            if (i > 0) {
                items.append(',');
            }
            items.append("""
                    {
                      "is_local": false,
                      "item": {
                        "id": "id-%d",
                        "type": "track",
                        "name": "Track %d",
                        "duration_ms": 200000,
                        "explicit": false,
                        "album": {"name": "Album"},
                        "artists": [{"name": "Artist %d"}]
                      }
                    }
                    """.formatted(idx, idx, idx));
        }
        items.append("]");
        String nextJson = nextUrl == null ? "null" : "\"https://api.spotify.com/v1/next\"";
        return "{\"items\":" + items + ",\"total\":" + total + ",\"next\":" + nextJson + "}";
    }
}
