package com.musictransfer.auth;

import com.musictransfer.config.AppProperties;
import com.musictransfer.exception.BadRequestException;
import com.musictransfer.exception.OAuthException;
import com.musictransfer.integration.common.MusicPlatformAdapter;
import com.musictransfer.integration.common.OAuthTokenBundle;
import com.musictransfer.integration.common.PlatformAdapterRegistry;
import com.musictransfer.integration.common.PlatformType;
import com.musictransfer.integration.common.PlatformUserProfile;
import com.musictransfer.security.CurrentUserService;
import com.musictransfer.security.TokenEncryptionService;
import com.musictransfer.user.AppUserEntity;
import com.musictransfer.user.AppUserRepository;
import com.musictransfer.user.ConnectedAccountEntity;
import com.musictransfer.user.ConnectedAccountRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Coordinates OAuth 2.0 state generation, callback validation, encrypted token storage, and disconnection.
 */
@Service
public class OAuthService {

    private static final long STATE_TTL_SECONDS = 600L;

    private final PlatformAdapterRegistry adapterRegistry;
    private final OAuthStateRepository stateRepository;
    private final ConnectedAccountRepository accountRepository;
    private final AppUserRepository userRepository;
    private final CurrentUserService currentUserService;
    private final TokenEncryptionService encryptionService;
    private final AppProperties properties;
    private final SecureRandom secureRandom = new SecureRandom();

    public OAuthService(
            PlatformAdapterRegistry adapterRegistry,
            OAuthStateRepository stateRepository,
            ConnectedAccountRepository accountRepository,
            AppUserRepository userRepository,
            CurrentUserService currentUserService,
            TokenEncryptionService encryptionService,
            AppProperties properties
    ) {
        this.adapterRegistry = adapterRegistry;
        this.stateRepository = stateRepository;
        this.accountRepository = accountRepository;
        this.userRepository = userRepository;
        this.currentUserService = currentUserService;
        this.encryptionService = encryptionService;
        this.properties = properties;
    }

    @Transactional
    public String initiateOAuth(
            PlatformType platform,
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        MusicPlatformAdapter adapter = adapterRegistry.getAdapter(platform);
        AppUserEntity user = currentUserService.getOrCreateSessionUser(request, response);
        stateRepository.deleteByExpiresAtBefore(Instant.now());

        String state = generateSecureState();
        OAuthStateEntity stateEntity = new OAuthStateEntity();
        stateEntity.setState(state);
        stateEntity.setUserId(user.getId());
        stateEntity.setPlatform(platform);
        stateEntity.setRedirectAfter(properties.getFrontendUrl());
        stateEntity.setExpiresAt(Instant.now().plusSeconds(STATE_TTL_SECONDS));
        stateRepository.save(stateEntity);

        return adapter.buildAuthorizationUrl(state);
    }

    @Transactional
    public String handleCallback(
            PlatformType expectedPlatform,
            String code,
            String state,
            String error,
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        if (error != null && !error.isBlank()) {
            throw new OAuthException("OAUTH_PROVIDER_ERROR", "Authorization was denied or failed: " + error);
        }
        if (code == null || code.isBlank() || state == null || state.isBlank()) {
            throw new OAuthException("OAUTH_INVALID_CALLBACK", "Missing OAuth code or state parameter.");
        }

        OAuthStateEntity storedState = stateRepository.findById(state)
                .orElseThrow(() -> new OAuthException("OAUTH_INVALID_STATE", "Invalid or already used OAuth state."));

        // Single-use state consumption prevents replay attacks.
        stateRepository.delete(storedState);

        if (storedState.getPlatform() != expectedPlatform) {
            throw new OAuthException("OAUTH_PLATFORM_MISMATCH", "OAuth state does not match callback platform.");
        }
        if (storedState.getExpiresAt().isBefore(Instant.now())) {
            throw new OAuthException("OAUTH_STATE_EXPIRED", "OAuth authorization session expired. Please try again.");
        }

        AppUserEntity user = userRepository.findById(storedState.getUserId())
                .orElseThrow(() -> new OAuthException("OAUTH_USER_NOT_FOUND", "Session user could not be resolved."));

        MusicPlatformAdapter adapter = adapterRegistry.getAdapter(expectedPlatform);
        OAuthTokenBundle tokenBundle = adapter.exchangeCodeForTokens(code);
        PlatformUserProfile profile = adapter.getCurrentUserProfile(tokenBundle.accessToken());

        if ((user.getEmail() == null || user.getEmail().isBlank()) && profile.email() != null) {
            user.setEmail(profile.email());
        }
        if (profile.displayName() != null && !profile.displayName().isBlank()
                && user.getUsername().startsWith("listener-")) {
            user.setUsername(profile.displayName());
        }
        userRepository.save(user);

        ConnectedAccountEntity account = accountRepository
                .findByUserIdAndPlatform(user.getId(), expectedPlatform)
                .orElseGet(ConnectedAccountEntity::new);

        account.setUser(user);
        account.setPlatform(expectedPlatform);
        account.setPlatformUserId(profile.platformUserId());
        account.setPlatformDisplayName(profile.displayName());
        account.setChannelId(profile.channelId());
        account.setChannelTitle(profile.channelTitle());
        account.setEncryptedAccessToken(encryptionService.encrypt(tokenBundle.accessToken()));
        if (tokenBundle.refreshToken() != null && !tokenBundle.refreshToken().isBlank()) {
            account.setEncryptedRefreshToken(encryptionService.encrypt(tokenBundle.refreshToken()));
        }
        account.setTokenType(tokenBundle.tokenType());
        account.setScopes(tokenBundle.scope());
        account.setExpiresAt(tokenBundle.expiresAt() != null
                ? tokenBundle.expiresAt()
                : Instant.now().plusSeconds(3600));
        accountRepository.save(account);

        currentUserService.establishSession(user, request, response);

        String baseRedirect = storedState.getRedirectAfter() != null
                ? storedState.getRedirectAfter()
                : properties.getFrontendUrl();
        String separator = baseRedirect.contains("?") ? "&" : "?";
        return baseRedirect + separator + "connected=" + expectedPlatform.name().toLowerCase();
    }

    @Transactional(readOnly = true)
    public AuthDtos.AuthStatusResponse getStatus() {
        Optional<UUID> userIdOpt = currentUserService.getCurrentUserId();
        if (userIdOpt.isEmpty()) {
            return new AuthDtos.AuthStatusResponse(false, null, null, null, List.of());
        }

        Optional<AppUserEntity> userOpt = userRepository.findById(userIdOpt.get());
        if (userOpt.isEmpty()) {
            return new AuthDtos.AuthStatusResponse(false, null, null, null, List.of());
        }

        AppUserEntity user = userOpt.get();
        List<AuthDtos.ConnectedPlatformDto> accounts = accountRepository.findByUserId(user.getId()).stream()
                .map(acc -> new AuthDtos.ConnectedPlatformDto(
                        acc.getPlatform(),
                        acc.getPlatformUserId(),
                        acc.getPlatformDisplayName(),
                        acc.getChannelId(),
                        acc.getChannelTitle(),
                        acc.getExpiresAt(),
                        acc.getExpiresAt() != null && acc.getExpiresAt().isBefore(Instant.now())
                ))
                .toList();

        return new AuthDtos.AuthStatusResponse(
                true,
                user.getId(),
                user.getUsername(),
                user.getEmail(),
                accounts
        );
    }

    @Transactional
    public void disconnect(PlatformType platform) {
        UUID userId = currentUserService.requireCurrentUserId();
        if (accountRepository.findByUserIdAndPlatform(userId, platform).isEmpty()) {
            throw new BadRequestException("NOT_CONNECTED", platform + " account is not connected.");
        }
        accountRepository.deleteByUserIdAndPlatform(userId, platform);
    }

    private String generateSecureState() {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
