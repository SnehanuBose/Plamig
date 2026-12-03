package com.musictransfer.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * Typed application configuration bound from {@code application.yml} and environment variables.
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "app")
public class AppProperties {

    private String frontendUrl = "http://localhost:5173";
    private Cors cors = new Cors();
    private Security security = new Security();
    private Spotify spotify = new Spotify();
    private YouTube youtube = new YouTube();
    private Matching matching = new Matching();
    private Http http = new Http();

    @Getter
    @Setter
    public static class Cors {
        private List<String> allowedOrigins = new ArrayList<>(List.of("http://localhost:5173"));
    }

    @Getter
    @Setter
    public static class Security {
        private String tokenEncryptionKey;
        private int rateLimitRequestsPerMinute = 120;
    }

    @Getter
    @Setter
    public static class Spotify {
        private String clientId = "";
        private String clientSecret = "";
        private String redirectUri = "http://127.0.0.1:8080/api/auth/spotify/callback";
        private String authUrl = "https://accounts.spotify.com/authorize";
        private String tokenUrl = "https://accounts.spotify.com/api/token";
        private String apiBaseUrl = "https://api.spotify.com/v1";
        private String scopes = "playlist-read-private playlist-read-collaborative user-read-private";
        private int pageSize = 50;
    }

    @Getter
    @Setter
    public static class YouTube {
        private String clientId = "";
        private String clientSecret = "";
        private String redirectUri = "http://localhost:8080/api/auth/google/callback";
        private String authUrl = "https://accounts.google.com/o/oauth2/v2/auth";
        private String tokenUrl = "https://oauth2.googleapis.com/token";
        private String userinfoUrl = "https://openidconnect.googleapis.com/v1/userinfo";
        private String apiBaseUrl = "https://youtube.googleapis.com/youtube/v3";
        private String scopes = "https://www.googleapis.com/auth/youtube openid email profile";
        private int searchMaxResults = 8;
        private int cacheTtlDays = 29;
    }

    @Getter
    @Setter
    public static class Matching {
        private double highConfidenceThreshold = 0.82;
        private double mediumConfidenceThreshold = 0.55;
        private int maxCandidates = 5;
    }

    @Getter
    @Setter
    public static class Http {
        private int connectTimeoutMs = 5000;
        private int readTimeoutMs = 10000;
        private int maxRetries = 3;
        private long initialBackoffMs = 400;
    }
}
