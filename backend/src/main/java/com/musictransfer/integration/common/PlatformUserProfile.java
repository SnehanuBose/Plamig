package com.musictransfer.integration.common;

/**
 * Normalized profile of the user's connected streaming account or channel.
 */
public record PlatformUserProfile(
        String platformUserId,
        String displayName,
        String email,
        String channelId,
        String channelTitle
) {
}
