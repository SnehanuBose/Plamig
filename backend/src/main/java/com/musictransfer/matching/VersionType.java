package com.musictransfer.matching;

/**
 * Recognized musical recording variants used to prevent mismatched live/remix/karaoke substitutions.
 */
public enum VersionType {
    STUDIO,
    LIVE,
    REMIX,
    ACOUSTIC,
    INSTRUMENTAL,
    COVER,
    REMASTERED,
    RADIO_EDIT,
    KARAOKE,
    FAN_UPLOAD
}
