package com.musictransfer.security;

import java.security.Principal;
import java.util.UUID;

/**
 * Authenticated principal stored inside Spring Security's HttpSession context.
 */
public record AppUserPrincipal(UUID userId, String username) implements Principal {
    @Override
    public String getName() {
        return userId.toString();
    }
}
