package com.musictransfer.integration.youtube;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Resolves Spotify track IDs to YouTube / YouTube Music video IDs via the free Odesli (Songlink) API,
 * avoiding YouTube Data API search.list quota consumption whenever a match is already indexed.
 */
@Component
public class OdesliClient {

    private static final Logger log = LoggerFactory.getLogger(OdesliClient.class);
    private static final String ODESLI_API_URL = "https://api.song.link/v1-alpha.1/links";

    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    @Autowired
    public OdesliClient(RestClient.Builder restClientBuilder, ObjectMapper objectMapper) {
        this(restClientBuilder.build(), objectMapper);
    }

    public OdesliClient(RestClient restClient, ObjectMapper objectMapper) {
        this.restClient = restClient;
        this.objectMapper = objectMapper;
    }

    /**
     * Looks up YouTube Music and YouTube video IDs for a given Spotify track ID.
     * Returns an empty list on any error or miss so callers can fall back to YouTube search.
     */
    public List<String> findYouTubeVideoIds(String spotifyTrackId) {
        if (spotifyTrackId == null || spotifyTrackId.isBlank()) {
            return List.of();
        }

        URI uri = UriComponentsBuilder.fromUriString(ODESLI_API_URL)
                .queryParam("url", "https://open.spotify.com/track/" + spotifyTrackId.trim())
                .queryParam("userCountry", "US")
                .build()
                .encode()
                .toUri();

        try {
            String body = restClient.get()
                    .uri(uri)
                    .retrieve()
                    .body(String.class);
            if (body == null || body.isBlank()) {
                return List.of();
            }

            JsonNode root = objectMapper.readTree(body);
            JsonNode linksByPlatform = root.get("linksByPlatform");
            JsonNode entitiesByUniqueId = root.get("entitiesByUniqueId");
            if (linksByPlatform == null || entitiesByUniqueId == null) {
                return List.of();
            }

            Set<String> videoIds = new LinkedHashSet<>();
            extractPlatformVideoId(linksByPlatform, entitiesByUniqueId, "youtubeMusic", videoIds);
            extractPlatformVideoId(linksByPlatform, entitiesByUniqueId, "youtube", videoIds);
            return new ArrayList<>(videoIds);
        } catch (Exception ex) {
            log.debug("Odesli lookup failed for Spotify track {}: {}", spotifyTrackId, ex.getMessage());
            return List.of();
        }
    }

    private void extractPlatformVideoId(
            JsonNode linksByPlatform,
            JsonNode entitiesByUniqueId,
            String platformKey,
            Set<String> videoIds
    ) {
        JsonNode platformNode = linksByPlatform.get(platformKey);
        if (platformNode == null || !platformNode.has("entityUniqueId")) {
            return;
        }
        String uniqueId = platformNode.get("entityUniqueId").asText();
        if (uniqueId == null || uniqueId.isBlank()) {
            return;
        }
        JsonNode entityNode = entitiesByUniqueId.get(uniqueId);
        if (entityNode != null && entityNode.has("id")) {
            String videoId = entityNode.get("id").asText();
            if (videoId != null && !videoId.isBlank()) {
                videoIds.add(videoId);
            }
        }
    }
}
