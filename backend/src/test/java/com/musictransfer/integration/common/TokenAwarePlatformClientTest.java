package com.musictransfer.integration.common;

import com.musictransfer.config.AppProperties;
import com.musictransfer.exception.OAuthException;
import com.musictransfer.exception.PlatformApiException;
import com.musictransfer.exception.TokenRefreshFailedException;
import com.musictransfer.security.TokenEncryptionService;
import com.musictransfer.user.AppUserEntity;
import com.musictransfer.user.ConnectedAccountEntity;
import com.musictransfer.user.ConnectedAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TokenAwarePlatformClientTest {

    @Mock
    private ConnectedAccountRepository accountRepository;
    @Mock
    private MusicPlatformAdapter spotifyAdapter;

    private TokenEncryptionService encryptionService;
    private TokenAwarePlatformClient client;

    @BeforeEach
    void setUp() {
        AppProperties props = new AppProperties();
        props.getSecurity().setTokenEncryptionKey("MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=");
        encryptionService = new TokenEncryptionService(props);
        when(spotifyAdapter.getPlatformType()).thenReturn(PlatformType.SPOTIFY);
        client = new TokenAwarePlatformClient(
                accountRepository,
                encryptionService,
                new PlatformAdapterRegistry(List.of(spotifyAdapter))
        );
    }

    @Test
    void expiredAccessTokenTriggersProactiveRefreshBeforeCallingPlatform() {
        UUID userId = UUID.randomUUID();
        ConnectedAccountEntity account = buildAccount(userId, "old-access", "refresh-1", Instant.now().minusSeconds(300));
        when(accountRepository.findByUserIdAndPlatform(userId, PlatformType.SPOTIFY)).thenReturn(Optional.of(account));
        when(accountRepository.findById(account.getId())).thenReturn(Optional.of(account));
        when(spotifyAdapter.refreshAccessToken("refresh-1")).thenReturn(
                new OAuthTokenBundle("fresh-access", "refresh-2", "Bearer", "scope", Instant.now().plusSeconds(3600))
        );
        when(accountRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        String result = client.execute(userId, PlatformType.SPOTIFY, (adapter, token) -> {
            assertEquals("fresh-access", token);
            return "ok";
        });

        assertEquals("ok", result);
        verify(spotifyAdapter).refreshAccessToken("refresh-1");
        assertEquals("fresh-access", encryptionService.decrypt(account.getEncryptedAccessToken()));
        assertEquals("refresh-2", encryptionService.decrypt(account.getEncryptedRefreshToken()));
    }

    @Test
    void unauthorized401TriggersReactiveRefreshAndSingleRetry() {
        UUID userId = UUID.randomUUID();
        ConnectedAccountEntity account = buildAccount(userId, "revoked-access", "refresh-1", Instant.now().plusSeconds(1800));
        when(accountRepository.findByUserIdAndPlatform(userId, PlatformType.SPOTIFY)).thenReturn(Optional.of(account));
        when(accountRepository.findById(account.getId())).thenReturn(Optional.of(account));
        when(spotifyAdapter.refreshAccessToken("refresh-1")).thenReturn(
                new OAuthTokenBundle("refreshed-after-401", null, "Bearer", "scope", Instant.now().plusSeconds(3600))
        );
        when(accountRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        String result = client.execute(userId, PlatformType.SPOTIFY, (adapter, token) -> {
            if ("revoked-access".equals(token)) {
                throw new PlatformApiException(PlatformType.SPOTIFY, 401, "SPOTIFY_UNAUTHORIZED", "Expired", false);
            }
            return "retried-with-" + token;
        });

        assertEquals("retried-with-refreshed-after-401", result);
    }

    @Test
    void failedRefreshTokenThrowsTokenRefreshFailedException() {
        UUID userId = UUID.randomUUID();
        ConnectedAccountEntity account = buildAccount(userId, "expired-access", "bad-refresh", Instant.now().minusSeconds(60));
        when(accountRepository.findByUserIdAndPlatform(userId, PlatformType.SPOTIFY)).thenReturn(Optional.of(account));
        when(accountRepository.findById(account.getId())).thenReturn(Optional.of(account));
        when(spotifyAdapter.refreshAccessToken("bad-refresh"))
                .thenThrow(new OAuthException("SPOTIFY_OAUTH_FAILED", "invalid_grant"));

        assertThrows(TokenRefreshFailedException.class,
                () -> client.execute(userId, PlatformType.SPOTIFY, (a, t) -> "never"));
    }

    private ConnectedAccountEntity buildAccount(UUID userId, String access, String refresh, Instant expiresAt) {
        AppUserEntity user = new AppUserEntity();
        user.setId(userId);
        user.setUsername("alex");

        ConnectedAccountEntity account = new ConnectedAccountEntity();
        account.setId(UUID.randomUUID());
        account.setUser(user);
        account.setPlatform(PlatformType.SPOTIFY);
        account.setPlatformUserId("sp-1");
        account.setEncryptedAccessToken(encryptionService.encrypt(access));
        account.setEncryptedRefreshToken(encryptionService.encrypt(refresh));
        account.setExpiresAt(expiresAt);
        return account;
    }
}
