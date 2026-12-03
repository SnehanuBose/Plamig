package com.musictransfer.security;

import com.musictransfer.exception.UnauthorizedAccessException;
import com.musictransfer.user.AppUserEntity;
import com.musictransfer.user.AppUserRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Resolves or establishes the session-backed application user without leaking raw credentials.
 */
@Service
public class CurrentUserService {

    private final AppUserRepository userRepository;
    private final SecurityContextRepository securityContextRepository = new HttpSessionSecurityContextRepository();

    public CurrentUserService(AppUserRepository userRepository) {
        this.userRepository = userRepository;
    }

    public Optional<UUID> getCurrentUserId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated()
                && authentication.getPrincipal() instanceof AppUserPrincipal principal) {
            return Optional.of(principal.userId());
        }
        return Optional.empty();
    }

    public UUID requireCurrentUserId() {
        return getCurrentUserId().orElseThrow(() -> new UnauthorizedAccessException(
                "SESSION_REQUIRED",
                "Please connect your Spotify or Google account before performing this action."
        ));
    }

    public AppUserEntity requireCurrentUser() {
        UUID userId = requireCurrentUserId();
        return userRepository.findById(userId).orElseThrow(() -> new UnauthorizedAccessException(
                "USER_NOT_FOUND",
                "Active user session is no longer valid. Please reconnect."
        ));
    }

    public AppUserEntity getOrCreateSessionUser(HttpServletRequest request, HttpServletResponse response) {
        Optional<UUID> existingId = getCurrentUserId();
        if (existingId.isPresent()) {
            Optional<AppUserEntity> existing = userRepository.findById(existingId.get());
            if (existing.isPresent()) {
                return existing.get();
            }
        }
        AppUserEntity user = new AppUserEntity();
        user.setUsername("listener-" + UUID.randomUUID().toString().substring(0, 8));
        AppUserEntity saved = userRepository.save(user);
        establishSession(saved, request, response);
        return saved;
    }

    public void establishSession(AppUserEntity user, HttpServletRequest request, HttpServletResponse response) {
        AppUserPrincipal principal = new AppUserPrincipal(user.getId(), user.getUsername());
        Authentication auth = new UsernamePasswordAuthenticationToken(
                principal,
                null,
                List.of(new SimpleGrantedAuthority("ROLE_USER"))
        );
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(auth);
        SecurityContextHolder.setContext(context);
        if (request != null && response != null) {
            securityContextRepository.saveContext(context, request, response);
        }
    }
}
