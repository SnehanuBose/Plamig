package com.musictransfer.integration.common;

import com.musictransfer.exception.PlatformApiException;
import com.musictransfer.exception.TokenRefreshFailedException;
import com.musictransfer.exception.UnauthorizedAccessException;
import com.musictransfer.security.TokenEncryptionService;
import com.musictransfer.user.ConnectedAccountEntity;
import com.musictransfer.user.ConnectedAccountRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;

/**
 * Executes authenticated platform calls with proactive expiry checks, automatic refresh on 401,
 * and encrypted token persistence.
 */
@Slf4j
@Service
public class TokenAwarePlatformClient {

    private static final long PROACTIVE_REFRESH_BUFFER_SECONDS = 60L;

    private final ConnectedAccountRepository accountRepository;
    private final TokenEncryptionService encryptionService;
    private final PlatformAdapterRegistry adapterRegistry;
    private final ConcurrentHashMap<String, Object> refreshLocks = new ConcurrentHashMap<>();

    public TokenAwarePlatformClient(
            ConnectedAccountRepository accountRepository,
            TokenEncryptionService encryptionService,
            PlatformAdapterRegistry adapterRegistry
    ) {
        this.accountRepository = accountRepository;
        this.encryptionService = encryptionService;
        this.adapterRegistry = adapterRegistry;
    }

    public <R> R execute(
            UUID userId,
            PlatformType platform,
            BiFunction<MusicPlatformAdapter, String, R> operation
    ) {
        ConnectedAccountEntity account = loadAccount(userId, platform);
        MusicPlatformAdapter adapter = adapterRegistry.getAdapter(platform);
        String accessToken = ensureFreshAccessToken(account, adapter, false);

        try {
            return operation.apply(adapter, accessToken);
        } catch (PlatformApiException ex) {
            if (ex.getHttpStatus() == 401) {
                log.info("Received 401 from {} for user {}, attempting OAuth token refresh", platform, userId);
                ConnectedAccountEntity reloaded = loadAccount(userId, platform);
                String refreshedAccessToken = ensureFreshAccessToken(reloaded, adapter, true);
                return operation.apply(adapter, refreshedAccessToken);
            }
            throw ex;
        }
    }

    @Transactional
    public String ensureFreshAccessToken(
            ConnectedAccountEntity account,
            MusicPlatformAdapter adapter,
            boolean forceRefresh
    ) {
        boolean expiringSoon = account.getExpiresAt() == null
                || account.getExpiresAt().isBefore(Instant.now().plusSeconds(PROACTIVE_REFRESH_BUFFER_SECONDS));

        if (!forceRefresh && !expiringSoon) {
            return encryptionService.decrypt(account.getEncryptedAccessToken());
        }

        String lockKey = account.getId().toString();
        Object lock = refreshLocks.computeIfAbsent(lockKey, k -> new Object());
        synchronized (lock) {
            ConnectedAccountEntity latest = accountRepository.findById(account.getId())
                    .orElseThrow(() -> new UnauthorizedAccessException(
                            "ACCOUNT_DISCONNECTED",
                            "Platform connection no longer exists."
                    ));
            boolean stillNeedsRefresh = forceRefresh
                    || latest.getExpiresAt() == null
                    || latest.getExpiresAt().isBefore(Instant.now().plusSeconds(PROACTIVE_REFRESH_BUFFER_SECONDS));
            if (!stillNeedsRefresh) {
                return encryptionService.decrypt(latest.getEncryptedAccessToken());
            }

            String refreshToken = encryptionService.decrypt(latest.getEncryptedRefreshToken());
            if (refreshToken == null || refreshToken.isBlank()) {
                throw new TokenRefreshFailedException(
                        adapter.getPlatformType(),
                        "Your " + adapter.getPlatformType() + " session expired and no refresh token is available. Please reconnect."
                );
            }

            try {
                OAuthTokenBundle refreshed = adapter.refreshAccessToken(refreshToken);
                latest.setEncryptedAccessToken(encryptionService.encrypt(refreshed.accessToken()));
                if (refreshed.refreshToken() != null && !refreshed.refreshToken().isBlank()) {
                    latest.setEncryptedRefreshToken(encryptionService.encrypt(refreshed.refreshToken()));
                }
                if (refreshed.expiresAt() != null) {
                    latest.setExpiresAt(refreshed.expiresAt());
                }
                if (refreshed.scope() != null && !refreshed.scope().isBlank()) {
                    latest.setScopes(refreshed.scope());
                }
                accountRepository.save(latest);
                return refreshed.accessToken();
            } catch (TokenRefreshFailedException ex) {
                throw ex;
            } catch (RuntimeException ex) {
                throw new TokenRefreshFailedException(
                        adapter.getPlatformType(),
                        "Failed to refresh " + adapter.getPlatformType() + " OAuth token. Please reconnect your account.",
                        ex
                );
            }
        }
    }

    private ConnectedAccountEntity loadAccount(UUID userId, PlatformType platform) {
        return accountRepository.findByUserIdAndPlatform(userId, platform)
                .orElseThrow(() -> new UnauthorizedAccessException(
                        "PLATFORM_NOT_CONNECTED",
                        "Please connect your " + platform + " account first."
                ));
    }
}
