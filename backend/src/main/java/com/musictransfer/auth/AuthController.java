package com.musictransfer.auth;

import com.musictransfer.config.AppProperties;
import com.musictransfer.exception.OAuthException;
import com.musictransfer.integration.common.PlatformType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;

/**
 * REST endpoints for Spotify and Google OAuth 2.0 authentication and account status.
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final OAuthService oAuthService;
    private final AppProperties properties;

    public AuthController(OAuthService oAuthService, AppProperties properties) {
        this.oAuthService = oAuthService;
        this.properties = properties;
    }

    @GetMapping("/status")
    public ResponseEntity<AuthDtos.AuthStatusResponse> getAuthStatus() {
        return ResponseEntity.ok(oAuthService.getStatus());
    }

    @GetMapping("/spotify")
    public void connectSpotify(HttpServletRequest request, HttpServletResponse response) throws IOException {
        try {
            String url = oAuthService.initiateOAuth(PlatformType.SPOTIFY, request, response);
            response.sendRedirect(url);
        } catch (OAuthException ex) {
            redirectWithError(response, ex.getMessage());
        }
    }

    @GetMapping("/spotify/callback")
    public void spotifyCallback(
            @RequestParam(required = false) String code,
            @RequestParam(required = false) String state,
            @RequestParam(required = false) String error,
            HttpServletRequest request,
            HttpServletResponse response
    ) throws IOException {
        try {
            String redirect = oAuthService.handleCallback(
                    PlatformType.SPOTIFY, code, state, error, request, response
            );
            response.sendRedirect(redirect);
        } catch (OAuthException ex) {
            redirectWithError(response, ex.getMessage());
        }
    }

    @GetMapping("/google")
    public void connectGoogle(HttpServletRequest request, HttpServletResponse response) throws IOException {
        try {
            String url = oAuthService.initiateOAuth(PlatformType.YOUTUBE_MUSIC, request, response);
            response.sendRedirect(url);
        } catch (OAuthException ex) {
            redirectWithError(response, ex.getMessage());
        }
    }

    @GetMapping("/google/callback")
    public void googleCallback(
            @RequestParam(required = false) String code,
            @RequestParam(required = false) String state,
            @RequestParam(required = false) String error,
            HttpServletRequest request,
            HttpServletResponse response
    ) throws IOException {
        try {
            String redirect = oAuthService.handleCallback(
                    PlatformType.YOUTUBE_MUSIC, code, state, error, request, response
            );
            response.sendRedirect(redirect);
        } catch (OAuthException ex) {
            redirectWithError(response, ex.getMessage());
        }
    }

    @PostMapping("/disconnect/{platform}")
    public ResponseEntity<Void> disconnect(@PathVariable PlatformType platform) {
        oAuthService.disconnect(platform);
        return ResponseEntity.noContent().build();
    }

    private void redirectWithError(HttpServletResponse response, String message) throws IOException {
        String url = UriComponentsBuilder.fromUriString(properties.getFrontendUrl())
                .queryParam("authError", message)
                .build()
                .encode()
                .toUriString();
        response.sendRedirect(url);
    }
}
