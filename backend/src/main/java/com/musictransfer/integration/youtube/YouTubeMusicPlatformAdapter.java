package com.musictransfer.integration.youtube;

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
import com.musictransfer.matching.VersionType;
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
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Official YouTube Data API v3 adapter supporting YouTube Music playlist synchronization.
 */
@Component
public class YouTubeMusicPlatformAdapter implements MusicPlatformAdapter {

    private static final Pattern YOUTUBE_LIST_PARAM = Pattern.compile("[?&]list=([A-Za-z0-9_-]+)");
    private static final Pattern RAW_YOUTUBE_PLAYLIST_ID = Pattern.compile("^[A-Za-z0-9_-]{10,}$");

    private final AppProperties properties;
    private final ObjectMapper objectMapper;
    private final RetryExecutor retryExecutor;
    private final RestClient restClient;
    private final OdesliClient odesliClient;

    @Autowired
    public YouTubeMusicPlatformAdapter(
            AppProperties properties,
            ObjectMapper objectMapper,
            RetryExecutor retryExecutor,
            RestClient.Builder restClientBuilder,
            OdesliClient odesliClient
    ) {
        this(properties, objectMapper, retryExecutor, restClientBuilder.build(), odesliClient);
    }

    public YouTubeMusicPlatformAdapter(
            AppProperties properties,
            ObjectMapper objectMapper,
            RetryExecutor retryExecutor,
            RestClient restClient
    ) {
        this(properties, objectMapper, retryExecutor, restClient, null);
    }

    public YouTubeMusicPlatformAdapter(
            AppProperties properties,
            ObjectMapper objectMapper,
            RetryExecutor retryExecutor,
            RestClient restClient,
            OdesliClient odesliClient
    ) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.retryExecutor = retryExecutor;
        this.restClient = restClient;
        this.odesliClient = odesliClient;
    }

    @Override
    public PlatformType getPlatformType() {
        return PlatformType.YOUTUBE_MUSIC;
    }

    @Override
    public String buildAuthorizationUrl(String state) {
        requireOAuthConfigured();
        return UriComponentsBuilder.fromUriString(properties.getYoutube().getAuthUrl())
                .queryParam("client_id", properties.getYoutube().getClientId())
                .queryParam("redirect_uri", properties.getYoutube().getRedirectUri())
                .queryParam("response_type", "code")
                .queryParam("scope", properties.getYoutube().getScopes())
                .queryParam("access_type", "offline")
                .queryParam("prompt", "consent")
                .queryParam("include_granted_scopes", "true")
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
        form.add("client_id", properties.getYoutube().getClientId());
        form.add("client_secret", properties.getYoutube().getClientSecret());
        form.add("redirect_uri", properties.getYoutube().getRedirectUri());
        return executeTokenRequest(form);
    }

    @Override
    public OAuthTokenBundle refreshAccessToken(String refreshToken) {
        requireOAuthConfigured();
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "refresh_token");
        form.add("refresh_token", refreshToken);
        form.add("client_id", properties.getYoutube().getClientId());
        form.add("client_secret", properties.getYoutube().getClientSecret());
        return executeTokenRequest(form);
    }

    @Override
    public PlatformUserProfile getCurrentUserProfile(String accessToken) {
        String userId = "google-user";
        String displayName = "Google User";
        String email = null;

        try {
            URI userInfoUri = URI.create(properties.getYoutube().getUserinfoUrl());
            JsonNode info = executeGet(userInfoUri, accessToken, "google.userinfo");
            userId = textOrDefault(info, "sub", userId);
            displayName = textOrDefault(info, "name", displayName);
            email = textOrNull(info, "email");
        } catch (RuntimeException ignored) {
            // Fall back to YouTube channel profile when OpenID userinfo scope is not granted.
        }

        String channelId = null;
        String channelTitle = null;
        URI channelUri = UriComponentsBuilder
                .fromUriString(properties.getYoutube().getApiBaseUrl() + "/channels")
                .queryParam("part", "snippet")
                .queryParam("mine", "true")
                .build()
                .toUri();
        JsonNode channels = executeGet(channelUri, accessToken, "youtube.channels.list");
        JsonNode items = channels.get("items");
        if (items != null && items.isArray() && !items.isEmpty()) {
            JsonNode ch = items.get(0);
            channelId = textOrNull(ch, "id");
            if (ch.has("snippet")) {
                channelTitle = textOrNull(ch.get("snippet"), "title");
            }
            if ("google-user".equals(userId) && channelId != null) {
                userId = channelId;
            }
            if ("Google User".equals(displayName) && channelTitle != null) {
                displayName = channelTitle;
            }
        }

        return new PlatformUserProfile(userId, displayName, email, channelId, channelTitle);
    }

    @Override
    public String extractPlaylistId(String playlistUrlOrId) {
        if (playlistUrlOrId == null || playlistUrlOrId.isBlank()) {
            throw new InvalidPlaylistUrlException("YouTube playlist URL or ID must not be empty.");
        }
        String trimmed = playlistUrlOrId.trim();
        Matcher listMatcher = YOUTUBE_LIST_PARAM.matcher(trimmed);
        if (listMatcher.find()) {
            return listMatcher.group(1);
        }
        if (RAW_YOUTUBE_PLAYLIST_ID.matcher(trimmed).matches()) {
            return trimmed;
        }
        throw new InvalidPlaylistUrlException("Invalid YouTube / YouTube Music playlist URL or ID.");
    }

    @Override
    public PlatformPlaylist getPlaylistMetadata(String accessToken, String playlistId) {
        DestinationPlaylist details = getPlaylistDetails(accessToken, playlistId);
        return new PlatformPlaylist(
                details.playlistId(),
                details.title(),
                null,
                null,
                null,
                null,
                details.itemCount(),
                details.externalUrl()
        );
    }

    @Override
    public List<PlatformPlaylistItem> getPlaylistItems(String accessToken, String playlistId) {
        List<String> videoIds = getPlaylistTrackIds(accessToken, playlistId);
        List<PlatformPlaylistItem> items = new ArrayList<>();
        for (int i = 0; i < videoIds.size(); i++) {
            items.add(new PlatformPlaylistItem(
                    i, videoIds.get(i), videoIds.get(i), "YouTube", List.of(), null, 0, null, null, true, null
            ));
        }
        return items;
    }

    @Override
    public List<DestinationTrackCandidate> searchTracks(
            String accessToken,
            NormalizedTrackQuery query,
            int maxResults
    ) {
        List<String> videoIds = new ArrayList<>();
        boolean hasCustomOverride = query.customQueryOverride() != null && !query.customQueryOverride().isBlank();
        if (!hasCustomOverride && odesliClient != null && query.sourceTrackId() != null && !query.sourceTrackId().isBlank()) {
            videoIds.addAll(odesliClient.findYouTubeVideoIds(query.sourceTrackId()));
        }

        if (videoIds.isEmpty()) {
            String searchQuery = buildSearchQuery(query);
            int boundedMax = Math.max(1, Math.min(25, maxResults));

            URI searchUri = UriComponentsBuilder
                    .fromUriString(properties.getYoutube().getApiBaseUrl() + "/search")
                    .queryParam("part", "snippet")
                    .queryParam("type", "video")
                    .queryParam("videoCategoryId", "10")
                    .queryParam("maxResults", boundedMax)
                    .queryParam("q", searchQuery)
                    .build()
                    .encode()
                    .toUri();

            JsonNode searchResponse = executeGet(searchUri, accessToken, "youtube.search.list");
            JsonNode searchItems = searchResponse.get("items");
            if (searchItems == null || !searchItems.isArray() || searchItems.isEmpty()) {
                return List.of();
            }

            for (JsonNode item : searchItems) {
                JsonNode idNode = item.get("id");
                if (idNode != null && idNode.has("videoId")) {
                    String videoId = idNode.get("videoId").asText();
                    if (!videoId.isBlank()) {
                        videoIds.add(videoId);
                    }
                }
            }
        }
        if (videoIds.isEmpty()) {
            return List.of();
        }

        // Batch all candidate IDs into one 1-unit videos.list call to inspect durations and Art Track signals.
        URI videosUri = UriComponentsBuilder
                .fromUriString(properties.getYoutube().getApiBaseUrl() + "/videos")
                .queryParam("part", "snippet,contentDetails,status")
                .queryParam("id", String.join(",", videoIds))
                .build()
                .encode()
                .toUri();

        JsonNode videosResponse = executeGet(videosUri, accessToken, "youtube.videos.list");
        JsonNode videoItems = videosResponse.get("items");
        if (videoItems == null || !videoItems.isArray()) {
            return List.of();
        }

        List<DestinationTrackCandidate> candidates = new ArrayList<>();
        for (JsonNode video : videoItems) {
            candidates.add(parseVideoCandidate(video));
        }
        return candidates;
    }

    @Override
    public DestinationPlaylist createPlaylist(
            String accessToken,
            String title,
            String description,
            boolean isPublic
    ) {
        URI uri = UriComponentsBuilder
                .fromUriString(properties.getYoutube().getApiBaseUrl() + "/playlists")
                .queryParam("part", "snippet,status")
                .build()
                .toUri();

        Map<String, Object> snippet = new LinkedHashMap<>();
        snippet.put("title", title);
        snippet.put("description", description != null ? description : "Transferred by Plamig");

        Map<String, Object> status = new LinkedHashMap<>();
        status.put("privacyStatus", isPublic ? "public" : "private");

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("snippet", snippet);
        body.put("status", status);

        JsonNode created = executePost(uri, accessToken, body, "youtube.playlists.insert");
        String playlistId = textOrNull(created, "id");
        if (playlistId == null || playlistId.isBlank()) {
            throw new PlatformApiException(
                    PlatformType.YOUTUBE_MUSIC, 502, "YOUTUBE_PLAYLIST_CREATE_FAILED",
                    "YouTube did not return a playlist ID after creation.", true
            );
        }
        return new DestinationPlaylist(
                playlistId,
                created.has("snippet") ? textOrDefault(created.get("snippet"), "title", title) : title,
                buildYouTubeMusicPlaylistUrl(playlistId),
                0
        );
    }

    @Override
    public DestinationAddedItem addTrackToPlaylist(
            String accessToken,
            String playlistId,
            String destinationTrackId,
            int position
    ) {
        URI uri = UriComponentsBuilder
                .fromUriString(properties.getYoutube().getApiBaseUrl() + "/playlistItems")
                .queryParam("part", "snippet")
                .build()
                .toUri();

        Map<String, Object> resourceId = new LinkedHashMap<>();
        resourceId.put("kind", "youtube#video");
        resourceId.put("videoId", destinationTrackId);

        Map<String, Object> snippet = new LinkedHashMap<>();
        snippet.put("playlistId", playlistId);
        snippet.put("resourceId", resourceId);
        if (position >= 0) {
            snippet.put("position", position);
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("snippet", snippet);

        JsonNode inserted = executePost(uri, accessToken, body, "youtube.playlistItems.insert");
        String itemId = textOrDefault(inserted, "id", "");
        int actualPos = inserted.has("snippet") && inserted.get("snippet").has("position")
                ? inserted.get("snippet").get("position").asInt(position)
                : position;
        return new DestinationAddedItem(itemId, destinationTrackId, actualPos);
    }

    @Override
    public DestinationPlaylist getPlaylistDetails(String accessToken, String playlistId) {
        URI uri = UriComponentsBuilder
                .fromUriString(properties.getYoutube().getApiBaseUrl() + "/playlists")
                .queryParam("part", "snippet,contentDetails")
                .queryParam("id", playlistId)
                .build()
                .toUri();
        JsonNode response = executeGet(uri, accessToken, "youtube.playlists.list");
        JsonNode items = response.get("items");
        if (items == null || !items.isArray() || items.isEmpty()) {
            throw new ResourceNotFoundException("Destination YouTube Music playlist not found: " + playlistId);
        }
        JsonNode playlist = items.get(0);
        String title = playlist.has("snippet") ? textOrDefault(playlist.get("snippet"), "title", "Playlist") : "Playlist";
        int count = playlist.has("contentDetails") && playlist.get("contentDetails").has("itemCount")
                ? playlist.get("contentDetails").get("itemCount").asInt(0)
                : 0;
        return new DestinationPlaylist(playlistId, title, buildYouTubeMusicPlaylistUrl(playlistId), count);
    }

    @Override
    public List<String> getPlaylistTrackIds(String accessToken, String playlistId) {
        List<String> videoIds = new ArrayList<>();
        String pageToken = null;
        do {
            UriComponentsBuilder builder = UriComponentsBuilder
                    .fromUriString(properties.getYoutube().getApiBaseUrl() + "/playlistItems")
                    .queryParam("part", "snippet")
                    .queryParam("playlistId", playlistId)
                    .queryParam("maxResults", 50);
            if (pageToken != null && !pageToken.isBlank()) {
                builder.queryParam("pageToken", pageToken);
            }
            JsonNode page = executeGet(builder.build().encode().toUri(), accessToken, "youtube.playlistItems.list");
            JsonNode items = page.get("items");
            if (items != null && items.isArray()) {
                for (JsonNode item : items) {
                    JsonNode snippet = item.get("snippet");
                    if (snippet != null && snippet.has("resourceId") && snippet.get("resourceId").has("videoId")) {
                        videoIds.add(snippet.get("resourceId").get("videoId").asText());
                    }
                }
            }
            pageToken = textOrNull(page, "nextPageToken");
        } while (pageToken != null && !pageToken.isBlank());
        return videoIds;
    }

    private DestinationTrackCandidate parseVideoCandidate(JsonNode video) {
        String id = textOrDefault(video, "id", "");
        JsonNode snippet = video.get("snippet");
        JsonNode contentDetails = video.get("contentDetails");
        JsonNode status = video.get("status");

        String title = snippet != null ? textOrDefault(snippet, "title", "") : "";
        String channelTitle = snippet != null ? textOrDefault(snippet, "channelTitle", "") : "";
        String description = snippet != null ? textOrDefault(snippet, "description", "") : "";
        String categoryId = snippet != null ? textOrNull(snippet, "categoryId") : null;

        int durationMs = 0;
        if (contentDetails != null && contentDetails.has("duration")) {
            durationMs = parseIsoDurationMs(contentDetails.get("duration").asText(""));
        }

        boolean regionAllowed = true;
        if (contentDetails != null && contentDetails.has("regionRestriction")) {
            JsonNode rr = contentDetails.get("regionRestriction");
            if (rr.has("allowed") && rr.get("allowed").isArray() && rr.get("allowed").isEmpty()) {
                regionAllowed = false;
            }
        }

        boolean embeddable = status == null || !status.has("embeddable") || status.get("embeddable").asBoolean(true);
        boolean artTrack = channelTitle.endsWith(" - Topic")
                || description.contains("Auto-generated by YouTube");
        String normalizedArtist = channelTitle.endsWith(" - Topic")
                ? channelTitle.substring(0, channelTitle.length() - " - Topic".length()).trim()
                : channelTitle;

        String albumHint = extractAlbumHintFromDescription(description);
        return new DestinationTrackCandidate(
                id,
                title,
                normalizedArtist,
                albumHint,
                durationMs,
                description,
                categoryId,
                artTrack,
                embeddable,
                regionAllowed,
                "https://music.youtube.com/watch?v=" + id
        );
    }

    private String buildSearchQuery(NormalizedTrackQuery query) {
        if (query.customQueryOverride() != null && !query.customQueryOverride().isBlank()) {
            return query.customQueryOverride().trim();
        }
        StringBuilder sb = new StringBuilder();
        sb.append(query.title()).append(" ").append(query.primaryArtist());
        if (query.expectedVersion() != null && query.expectedVersion() != VersionType.STUDIO) {
            switch (query.expectedVersion()) {
                case LIVE -> sb.append(" live");
                case REMIX -> sb.append(" remix");
                case ACOUSTIC -> sb.append(" acoustic");
                case INSTRUMENTAL -> sb.append(" instrumental");
                case COVER -> sb.append(" cover");
                case REMASTERED -> sb.append(" remastered");
                default -> {
                }
            }
        }
        return sb.toString().trim();
    }

    private int parseIsoDurationMs(String iso) {
        if (iso == null || iso.isBlank()) {
            return 0;
        }
        try {
            return (int) Math.min(Integer.MAX_VALUE, Duration.parse(iso).toMillis());
        } catch (Exception ignored) {
            return 0;
        }
    }

    private String extractAlbumHintFromDescription(String description) {
        if (description == null || description.isBlank()) {
            return null;
        }
        // Auto-generated YouTube Art Track descriptions typically list "Title · Artist \n\n Album \n\n ℗ ...".
        String[] lines = description.split("\\R+");
        for (String line : lines) {
            String trimmed = line.trim();
            if (!trimmed.isEmpty()
                    && !trimmed.startsWith("Provided to YouTube")
                    && !trimmed.startsWith("Auto-generated by YouTube")
                    && !trimmed.startsWith("Released on:")
                    && !trimmed.contains("·")) {
                return trimmed;
            }
        }
        return null;
    }

    private OAuthTokenBundle executeTokenRequest(MultiValueMap<String, String> form) {
        try {
            String raw = restClient.post()
                    .uri(URI.create(properties.getYoutube().getTokenUrl()))
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(String.class);
            JsonNode json = objectMapper.readTree(raw);
            String accessToken = textOrNull(json, "access_token");
            if (accessToken == null || accessToken.isBlank()) {
                throw new OAuthException("GOOGLE_TOKEN_ERROR", "Google token response did not include access_token.");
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
                    "GOOGLE_OAUTH_FAILED",
                    "Google token endpoint returned HTTP " + ex.getStatusCode().value() + "."
            );
        } catch (ResourceAccessException ex) {
            throw new OAuthException("GOOGLE_OAUTH_TIMEOUT", "Timed out communicating with Google OAuth server.", ex);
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
                throw translateYouTubeError(ex);
            } catch (ResourceAccessException ex) {
                throw new PlatformApiException(
                        PlatformType.YOUTUBE_MUSIC, 504, "YOUTUBE_NETWORK_TIMEOUT",
                        "Network timeout while contacting YouTube Data API.", true, null, ex
                );
            }
        });
    }

    private JsonNode executePost(URI uri, String accessToken, Object payload, String operationName) {
        return retryExecutor.execute(operationName, () -> {
            try {
                String jsonBody = objectMapper.writeValueAsString(payload);
                String raw = restClient.post()
                        .uri(uri)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(jsonBody)
                        .retrieve()
                        .body(String.class);
                return objectMapper.readTree(raw);
            } catch (RestClientResponseException ex) {
                throw translateYouTubeError(ex);
            } catch (ResourceAccessException ex) {
                throw new PlatformApiException(
                        PlatformType.YOUTUBE_MUSIC, 504, "YOUTUBE_NETWORK_TIMEOUT",
                        "Network timeout while writing to YouTube Data API.", true, null, ex
                );
            }
        });
    }

    private RuntimeException translateYouTubeError(RestClientResponseException ex) {
        int status = ex.getStatusCode().value();
        String body = ex.getResponseBodyAsString();

        if (status == 401) {
            return new PlatformApiException(
                    PlatformType.YOUTUBE_MUSIC, 401, "YOUTUBE_UNAUTHORIZED",
                    "Google OAuth access token expired or was revoked.", false
            );
        }
        if (status == 403 && body != null
                && (body.contains("quotaExceeded") || body.contains("dailyLimitExceeded"))) {
            return new QuotaExceededException(
                    PlatformType.YOUTUBE_MUSIC,
                    "YouTube Data API daily quota exhausted (resets at midnight PT). "
                            + "Your transfer progress is saved and can be resumed once quota resets."
            );
        }
        if (status == 429 || (status == 403 && body != null && body.contains("rateLimitExceeded"))) {
            return new RateLimitExceededException(
                    PlatformType.YOUTUBE_MUSIC,
                    "YouTube API rate limit reached.",
                    2L
            );
        }
        if (status == 404) {
            return new ResourceNotFoundException("Requested YouTube resource was not found.");
        }
        boolean retryable = status == 409 || status >= 500;
        return new PlatformApiException(
                PlatformType.YOUTUBE_MUSIC,
                status,
                "YOUTUBE_API_ERROR",
                "YouTube Data API returned HTTP " + status + ".",
                retryable
        );
    }

    private String buildYouTubeMusicPlaylistUrl(String playlistId) {
        return "https://music.youtube.com/playlist?list=" + playlistId;
    }

    private void requireOAuthConfigured() {
        if (properties.getYoutube().getClientId() == null || properties.getYoutube().getClientId().isBlank()
                || properties.getYoutube().getClientSecret() == null || properties.getYoutube().getClientSecret().isBlank()) {
            throw new OAuthException(
                    "GOOGLE_OAUTH_NOT_CONFIGURED",
                    "GOOGLE_CLIENT_ID and GOOGLE_CLIENT_SECRET environment variables are not configured."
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
