package com.musictransfer.integration.common;

import com.musictransfer.exception.BadRequestException;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Resolves registered {@link MusicPlatformAdapter} implementations by {@link PlatformType}.
 */
@Component
public class PlatformAdapterRegistry {

    private final List<MusicPlatformAdapter> adapters;

    public PlatformAdapterRegistry(List<MusicPlatformAdapter> adapters) {
        this.adapters = adapters;
    }

    public MusicPlatformAdapter getAdapter(PlatformType platformType) {
        return adapters.stream()
                .filter(adapter -> adapter.getPlatformType() == platformType)
                .findFirst()
                .orElseThrow(() -> new BadRequestException(
                        "UNSUPPORTED_PLATFORM",
                        "Platform integration is not enabled yet: " + platformType
                ));
    }
}
