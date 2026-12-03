package com.musictransfer.integration.spotify;

import com.musictransfer.common.RetryExecutor;
import com.musictransfer.config.AppProperties;
import com.musictransfer.exception.InvalidPlaylistUrlException;
import com.musictransfer.exception.OAuthException;
import com.musictransfer.exception.PlatformApiException;
import com.musictransfer.exception.QuotaExceededException;
import com.musictransfer.exception.RateLimitExceededException;
import com.musictransfer.exception.ResourceNotFoundException;
import com.musictransfer.integration.common.DestinationAddedItem;
import com.musictransfer.integration.common.DestinationPlaylist;
import com.musictransfer.integration.common.DestinationTrackCandidate;
import com.musictransfer.integration.common.MusicPlatformAdapter;
import com.musictransfer.integration.common.NormalizedTrackQuery;
import com.musictransfer.integration.common.OAuthTokenBundle;
import com.musictransfer.integration.common.PlatformPlaylist;
import com.musictransfer.integration.common.PlatformPlaylistItem;
import com.musictransfer.integration.common.PlatformType;
import com.musictransfer.integration.common.PlatformUserProfile;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Spotify Web API adapter aligned with the February/March 2026 Development Mode specifications
 * ({@code GET /playlists/{id}/items}, {@code limit <= 50}, {@code item}/{@code track} fields, and ISRC support).
 */
@Component
public class SpotifyPlatformAdapter implements MusicPlatformAdapter {

    private static final Pattern SPOTIFY_PLAYLIST_URL_PATTERN = Pattern.compile(
            "^(?:https?://open\\.spotify\\.com/(?:intl-[a-zA-Z-]+/)?playlist/|spotify:playlist:)([A-Za-z0-9]{22})(?:[?/#].*)?$"
    );
    private static final Pattern RAW_SPOTIFY_ID_PATTERN = Pattern.compile("^[A-Za-z0-9]{22}$");

    private final AppProperties properties;
    private final ObjectMapper objectMapper;
    private final RetryExecutor retryExecutor;
    private final RestClient restClient;

    @Autowired
    public SpotifyPlatformAdapter(
            AppProperties properties,
            ObjectMapper objectMapper,
            RetryExecutor retryExecutor,
            RestClient.Builder restClientBuilder
    ) {
        this(properties, objectMapper, retryExecutor, restClientBuilder.build());
    }

    public SpotifyPlatformAdapter(
            AppProperties properties,
            ObjectMapper objectMapper,
            RetryExecutor retryExecutor,
            RestClient restClient
    ) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.retryExecutor = retryExecutor;
        this.restClient = restClient;
    }

    @Override
    public PlatformType getPlatformType() {
        return PlatformType.SPOTIFY;
    }

    @Override
    public String buildAuthorizationUrl(String state) {
        requireOAuthConfigured();
        return UriComponentsBuilder.fromUriString(properties.getSpotify().getAuthUrl())
                .queryParam("client_id", properties.getSpotify().getClientId())
                .queryParam("response_type", "code")
                .queryParam("redirect_uri", properties.getSpotify().getRedirectUri())
                .queryParam("scope", properties.getSpotify().getScopes())
                .queryParam("state", state)
                .build()
                .encode()
                .toUriString();
    }

    @Override
    public OAuthTokenBundle exchangeCodeForTokens(String code) {
        requireOAuthConfigured();
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "authorization_code");
        form.add("code", code);
        form.add("redirect_uri", properties.getSpotify().getRedirectUri());
        return executeTokenRequest(form);
    }

    @Override
    public OAuthTokenBundle refreshAccessToken(String refreshToken) {
        requireOAuthConfigured();
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "refresh_token");
        form.add("refresh_token", refreshToken);
        return executeTokenRequest(form);
    }

    @Override
    public PlatformUserProfile getCurrentUserProfile(String accessToken) {
        URI uri = UriComponentsBuilder.fromUriString(properties.getSpotify().getApiBaseUrl() + "/me")
                .build().toUri();
        JsonNode root = executeGet(uri, accessToken, "spotify.getCurrentUserProfile");
        String userId = textOrNull(root, "id");
        String displayName = textOrNull(root, "display_name");
        String email = textOrNull(root, "email");
        return new PlatformUserProfile(
                userId != null ? userId : "spotify-user",
                displayName != null ? displayName : userId,
                email,
                null,
                null
        );
    }

    @Override
    public String extractPlaylistId(String playlistUrlOrId) {
        if (playlistUrlOrId == null || playlistUrlOrId.isBlank()) {
            throw new InvalidPlaylistUrlException("Spotify playlist URL or ID must not be empty.");
        }
        String trimmed = playlistUrlOrId.trim();
        Matcher urlMatcher = SPOTIFY_PLAYLIST_URL_PATTERN.matcher(trimmed);
        if (urlMatcher.matches()) {
            return urlMatcher.group(1);
        }
        if (RAW_SPOTIFY_ID_PATTERN.matcher(trimmed).matches()) {
            return trimmed;
        }
        throw new InvalidPlaylistUrlException(
                "Invalid Spotify playlist URL. Expected https://open.spotify.com/playlist/{id} or spotify:playlist:{id}."
        );
    }

    @Override
    public PlatformPlaylist getPlaylistMetadata(String accessToken, String playlistId) {
        URI uri = UriComponentsBuilder
                .fromUriString(properties.getSpotify().getApiBaseUrl() + "/playlists/{id}")
                .queryParam("fields", "id,name,description,images,external_urls,owner(id,display_name),items(total),tracks(total)")
                .buildAndExpand(playlistId)
                .encode()
                .toUri();
        JsonNode root = executeGet(uri, accessToken, "spotify.getPlaylistMetadata");

        String imageUrl = null;
        JsonNode images = root.get("images");
        if (images != null && images.isArray() && !images.isEmpty()) {
            imageUrl = textOrNull(images.get(0), "url");
        }
        JsonNode owner = root.get("owner");
        int totalTracks = 0;
        if (root.has("items") && root.get("items").has("total")) {
            totalTracks = root.get("items").get("total").asInt(0);
        } else if (root.has("tracks") && root.get("tracks").has("total")) {
            totalTracks = root.get("tracks").get("total").asInt(0);
        }

        return new PlatformPlaylist(
                textOrDefault(root, "id", playlistId),
                textOrDefault(root, "name", "Untitled Spotify Playlist"),
                textOrNull(root, "description"),
                imageUrl,
                owner != null ? textOrNull(owner, "id") : null,
                owner != null ? textOrNull(owner, "display_name") : null,
                totalTracks,
                root.has("external_urls") ? textOrNull(root.get("external_urls"), "spotify") : null
        );
    }

    @Override
    public List<PlatformPlaylistItem> getPlaylistItems(String accessToken, String playlistId) {
        int pageSize = Math.min(50, Math.max(1, properties.getSpotify().getPageSize()));
        int offset = 0;
        int positionIndex = 0;
        List<PlatformPlaylistItem> collected = new ArrayList<>();

        while (true) {
            URI uri = UriComponentsBuilder
                    .fromUriString(properties.getSpotify().getApiBaseUrl() + "/playlists/{id}/items")
                    .queryParam("limit", pageSize)
                    .queryParam("offset", offset)
                    .queryParam("additional_types", "track,episode")
                    .buildAndExpand(playlistId)
                    .encode()
                    .toUri();

            JsonNode page = executeGet(uri, accessToken, "spotify.getPlaylistItems");
            JsonNode itemsNode = page.get("items");
            if (itemsNode == null || !itemsNode.isArray() || itemsNode.isEmpty()) {
                break;
            }

            for (JsonNode entry : itemsNode) {
                collected.add(parsePlaylistItem(entry, positionIndex++));
            }

            boolean hasNext = page.has("next") && !page.get("next").isNull()
                    && !page.get("next").asText("").isBlank();
            int total = page.has("total") ? page.get("total").asInt(collected.size()) : collected.size();
            offset += itemsNode.size();
            if (!hasNext || offset >= total) {
                break;
            }
        }
        return collected;
    }

    @Override
    public List<DestinationTrackCandidate> searchTracks(
            String accessToken,
            NormalizedTrackQuery query,
            int maxResults
    ) {
        throw new UnsupportedOperationException("Spotify destination search is not implemented in this MVP.");
    }

    @Override
    public DestinationPlaylist createPlaylist(
            String accessToken,
            String title,
            String description,
            boolean isPublic
    ) {
        throw new UnsupportedOperationException("Spotify destination creation is not implemented in this MVP.");
    }

    @Override
    public DestinationAddedItem addTrackToPlaylist(
            String accessToken,
            String playlistId,
            String destinationTrackId,
            int position
    ) {
        throw new UnsupportedOperationException("Spotify destination item insertion is not implemented in this MVP.");
    }

    @Override
    public DestinationPlaylist getPlaylistDetails(String accessToken, String playlistId) {
        PlatformPlaylist metadata = getPlaylistMetadata(accessToken, playlistId);
        return new DestinationPlaylist(
                metadata.playlistId(),
                metadata.name(),
                metadata.externalUrl(),
                metadata.totalTracks()
        );
    }

    @Override
    public List<String> getPlaylistTrackIds(String accessToken, String playlistId) {
        return getPlaylistItems(accessToken, playlistId).stream()
                .map(PlatformPlaylistItem::sourceTrackId)
                .toList();
    }

    private PlatformPlaylistItem parsePlaylistItem(JsonNode entry, int positionIndex) {
        boolean isLocal = entry.has("is_local") && entry.get("is_local").asBoolean(false);
        // Support both Feb 2026+ Development Mode (`item`) and Extended Quota (`track`) shapes.
        JsonNode mediaNode = entry.has("item") && !entry.get("item").isNull()
                ? entry.get("item")
                : entry.get("track");

        if (mediaNode == null || mediaNode.isNull()) {
            return new PlatformPlaylistItem(
                    positionIndex,
                    "unavailable-" + positionIndex,
                    "Unavailable Track",
                    "Unknown Artist",
                    List.of(),
                    null,
                    0,
                    null,
                    null,
                    false,
                    "Track is unavailable or removed on Spotify"
            );
        }

        String itemType = textOrDefault(mediaNode, "type", "track");
        String title = textOrDefault(mediaNode, "name", "Unknown Track");
        String id = textOrDefault(mediaNode, "id", "local-" + positionIndex);

        if (isLocal || (mediaNode.has("is_local") && mediaNode.get("is_local").asBoolean(false))) {
            return new PlatformPlaylistItem(
                    positionIndex,
                    id,
                    title,
                    extractPrimaryArtist(mediaNode),
                    extractAdditionalArtists(mediaNode),
                    extractAlbumName(mediaNode),
                    mediaNode.has("duration_ms") ? mediaNode.get("duration_ms").asInt(0) : 0,
                    null,
                    null,
                    false,
                    "Local audio file cannot be matched automatically"
            );
        }

        if (!"track".equalsIgnoreCase(itemType)) {
            return new PlatformPlaylistItem(
                    positionIndex,
                    id,
                    title,
                    "Podcast / Non-music",
                    List.of(),
                    null,
                    mediaNode.has("duration_ms") ? mediaNode.get("duration_ms").asInt(0) : 0,
                    null,
                    null,
                    false,
                    "Non-music Spotify item (" + itemType + ") skipped"
            );
        }

        boolean playable = true;
        String unavailableReason = null;
        if (mediaNode.has("is_playable") && !mediaNode.get("is_playable").asBoolean(true)) {
            playable = false;
            unavailableReason = "Track is not playable in the user's Spotify market";
        }
        if (mediaNode.has("restrictions") && mediaNode.get("restrictions").has("reason")) {
            playable = false;
            unavailableReason = "Restricted on Spotify: " + mediaNode.get("restrictions").get("reason").asText();
        }

        Boolean explicit = mediaNode.has("explicit") && !mediaNode.get("explicit").isNull()
                ? mediaNode.get("explicit").asBoolean()
                : null;

        String isrc = null;
        if (mediaNode.has("external_ids") && mediaNode.get("external_ids").has("isrc")) {
            isrc = textOrNull(mediaNode.get("external_ids"), "isrc");
        }

        return new PlatformPlaylistItem(
                positionIndex,
                id,
                title,
                extractPrimaryArtist(mediaNode),
                extractAdditionalArtists(mediaNode),
                extractAlbumName(mediaNode),
                mediaNode.has("duration_ms") ? mediaNode.get("duration_ms").asInt(0) : 0,
                explicit,
                isrc,
                playable,
                unavailableReason
        );
    }

    private String extractPrimaryArtist(JsonNode trackNode) {
        JsonNode artists = trackNode.get("artists");
        if (artists != null && artists.isArray() && !artists.isEmpty()) {
            return textOrDefault(artists.get(0), "name", "Unknown Artist");
        }
        return "Unknown Artist";
    }

    private List<String> extractAdditionalArtists(JsonNode trackNode) {
        JsonNode artists = trackNode.get("artists");
        if (artists == null || !artists.isArray() || artists.size() <= 1) {
            return List.of();
        }
        List<String> additional = new ArrayList<>();
        for (int i = 1; i < artists.size(); i++) {
            String name = textOrNull(artists.get(i), "name");
            if (name != null && !name.isBlank()) {
                additional.add(name);
            }
        }
        return additional;
    }

    private String extractAlbumName(JsonNode trackNode) {
        JsonNode album = trackNode.get("album");
        return album != null ? textOrNull(album, "name") : null;
    }

    private OAuthTokenBundle executeTokenRequest(MultiValueMap<String, String> form) {
        String credentials = properties.getSpotify().getClientId() + ":" + properties.getSpotify().getClientSecret();
        String basicAuth = "Basic " + Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8));
        try {
            String rawBody = restClient.post()
                    .uri(URI.create(properties.getSpotify().getTokenUrl()))
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .header(HttpHeaders.AUTHORIZATION, basicAuth)
                    .body(form)
                    .retrieve()
                    .body(String.class);

            JsonNode json = objectMapper.readTree(rawBody);
            String accessToken = textOrNull(json, "access_token");
            if (accessToken == null || accessToken.isBlank()) {
                throw new OAuthException("SPOTIFY_TOKEN_ERROR", "Spotify token response did not include access_token.");
            }
            int expiresIn = json.has("expires_in") ? json.get("expires_in").asInt(3600) : 3600;
            return new OAuthTokenBundle(
                    accessToken,
                    textOrNull(json, "refresh_token"),
                    textOrDefault(json, "token_type", "Bearer"),
                    textOrNull(json, "scope"),
                    Instant.now().plusSeconds(expiresIn)
            );
        } catch (RestClientResponseException ex) {
            throw new OAuthException(
                    "SPOTIFY_OAUTH_FAILED",
                    "Spotify token endpoint returned HTTP " + ex.getStatusCode().value() + "."
            );
        } catch (ResourceAccessException ex) {
            throw new OAuthException("SPOTIFY_OAUTH_TIMEOUT", "Timed out communicating with Spotify OAuth server.", ex);
        }
    }

    private JsonNode executeGet(URI uri, String accessToken, String operationName) {
        return retryExecutor.execute(operationName, () -> {
            try {
                String raw = restClient.get()
                        .uri(uri)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                        .retrieve()
                        .body(String.class);
                return objectMapper.readTree(raw);
            } catch (RestClientResponseException ex) {
                throw translateSpotifyError(ex);
            } catch (ResourceAccessException ex) {
                throw new PlatformApiException(
                        PlatformType.SPOTIFY,
                        504,
                        "SPOTIFY_NETWORK_TIMEOUT",
                        "Network timeout while contacting Spotify Web API.",
                        true,
                        null,
                        ex
                );
            }
        });
    }

    private RuntimeException translateSpotifyError(RestClientResponseException ex) {
        int status = ex.getStatusCode().value();
        String responseBody = ex.getResponseBodyAsString();
        if (status == 401) {
            return new PlatformApiException(
                    PlatformType.SPOTIFY, 401, "SPOTIFY_UNAUTHORIZED",
                    "Spotify access token expired or was revoked.", false
            );
        }
        if (status == 403) {
            return new PlatformApiException(
                    PlatformType.SPOTIFY, 403, "SPOTIFY_FORBIDDEN",
                    "Spotify denied playlist access (403 Forbidden). Under Spotify Development Mode rules, "
                            + "you can only extract playlists you own or collaborate on, and your account must be allowlisted.",
                    false
            );
        }
        if (status == 404) {
            return new ResourceNotFoundException("Spotify playlist was not found or is inaccessible.");
        }
        if (status == 429) {
            if (responseBody != null && responseBody.contains("QUOTA_EXCEEDED")) {
                return new QuotaExceededException(
                        PlatformType.SPOTIFY,
                        "Spotify Development Mode API quota exceeded. Please try again later."
                );
            }
            Long retryAfter = parseRetryAfter(ex.getResponseHeaders());
            return new RateLimitExceededException(
                    PlatformType.SPOTIFY,
                    "Spotify rate limit reached.",
                    retryAfter
            );
        }
        boolean retryable = status >= 500;
        return new PlatformApiException(
                PlatformType.SPOTIFY,
                status,
                "SPOTIFY_API_ERROR",
                "Spotify API returned HTTP " + status + ".",
                retryable
        );
    }

    private Long parseRetryAfter(HttpHeaders headers) {
        if (headers == null) {
            return 2L;
        }
        String raw = headers.getFirst("Retry-After");
        if (raw == null || raw.isBlank()) {
            return 2L;
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException ignored) {
            return 2L;
        }
    }

    private void requireOAuthConfigured() {
        if (properties.getSpotify().getClientId() == null || properties.getSpotify().getClientId().isBlank()
                || properties.getSpotify().getClientSecret() == null || properties.getSpotify().getClientSecret().isBlank()) {
            throw new OAuthException(
                    "SPOTIFY_OAUTH_NOT_CONFIGURED",
                    "SPOTIFY_CLIENT_ID and SPOTIFY_CLIENT_SECRET environment variables are not configured."
            );
        }
    }

    private String textOrNull(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) {
            return null;
        }
        return node.get(field).asText();
    }

    private String textOrDefault(JsonNode node, String field, String fallback) {
        String value = textOrNull(node, field);
        return (value == null || value.isBlank()) ? fallback : value;
    }
}
