package com.musictransfer.integration.youtube;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class OdesliClientTest {

    @Test
    void extractsYouTubeMusicAndYouTubeVideoIds() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        OdesliClient client = new OdesliClient(builder.build(), new ObjectMapper());

        String responseJson = """
                {
                  "linksByPlatform": {
                    "youtubeMusic": { "entityUniqueId": "YOUTUBE_VIDEO::ytm123" },
                    "youtube": { "entityUniqueId": "YOUTUBE_VIDEO::yt456" }
                  },
                  "entitiesByUniqueId": {
                    "YOUTUBE_VIDEO::ytm123": { "id": "ytm123" },
                    "YOUTUBE_VIDEO::yt456": { "id": "yt456" }
                  }
                }
                """;

        server.expect(requestTo("https://api.song.link/v1-alpha.1/links?url=https://open.spotify.com/track/sp123&userCountry=US"))
                .andRespond(withSuccess(responseJson, MediaType.APPLICATION_JSON));

        List<String> ids = client.findYouTubeVideoIds("sp123");
        assertThat(ids).containsExactly("ytm123", "yt456");
        server.verify();
    }

    @Test
    void returnsEmptyListWhenOdesliFails() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        OdesliClient client = new OdesliClient(builder.build(), new ObjectMapper());

        server.expect(requestTo("https://api.song.link/v1-alpha.1/links?url=https://open.spotify.com/track/sp123&userCountry=US"))
                .andRespond(withServerError());

        List<String> ids = client.findYouTubeVideoIds("sp123");
        assertThat(ids).isEmpty();
        server.verify();
    }
}
