package com.musictransfer.matching;

import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Normalizes track titles, artists, and detects recording version markers (live, remix, acoustic, karaoke, etc.).
 */
@Component
public class TrackMetadataNormalizer {

    private static final Pattern COMBINING_DIACRITICS = Pattern.compile("\\p{M}+");
    private static final Pattern VIDEO_NOISE_BRACKETS = Pattern.compile(
            "(?i)[\\[(][^\\])]*(official\\s*(music\\s*)?(video|audio|lyric|visualizer)|lyric\\s*video|hd|4k|hq|audio\\s*only|music\\s*video|topic)[\\])]"
    );
    private static final Pattern TRAILING_NOISE = Pattern.compile(
            "(?i)\\b(official\\s*(music\\s*)?(video|audio|lyric\\s*video|visualizer)|hd\\s*remaster(?:ed)?\\s*video|lyrics?)\\b"
    );
    private static final Pattern VERSION_BRACKET_REMAINDER = Pattern.compile(
            "(?i)[\\[(]\\s*(remaster(?:ed)?(\\s+\\d{4})?|\\d{4}\\s+remaster(?:ed)?|explicit|clean|radio\\s*edit|album\\s*version|single\\s*version)\\s*[\\])]"
    );
    private static final Pattern FEATURING_PATTERN = Pattern.compile("(?i)\\b(feat\\.?|ft\\.?|featuring)\\b.*");
    private static final Pattern NON_ALNUM = Pattern.compile("[^\\p{L}\\p{Nd}\\s]");
    private static final Pattern MULTI_SPACE = Pattern.compile("\\s+");

    private static final Pattern KARAOKE_PATTERN = Pattern.compile(
            "(?i)\\b(karaoke|sing[\\s-]*along|in\\s+the\\s+style\\s+of|tribute\\s+to)\\b"
    );
    private static final Pattern FAN_UPLOAD_PATTERN = Pattern.compile(
            "(?i)\\b(nightcore|8d\\s*audio|slowed\\s*(\\+|and)\\s*reverb|bass\\s*boosted|reaction|1\\s*hour|10\\s*hours|ai\\s*cover|mashup)\\b"
    );
    private static final Pattern LIVE_PATTERN = Pattern.compile(
            "(?i)(?:[\\[(]|\\s-\\s|\\b)(live(\\s+(at|in|from|version|recording|session|performance))?|concert|in\\s+concert)(?:[\\])]|\\b)"
    );
    private static final Pattern REMIX_PATTERN = Pattern.compile(
            "(?i)\\b(remix|rmx|club\\s*mix|extended\\s*mix|vip\\s*mix|dub\\s*mix|bootleg|rework)\\b"
    );
    private static final Pattern ACOUSTIC_PATTERN = Pattern.compile(
            "(?i)\\b(acoustic|unplugged|stripped)\\b"
    );
    private static final Pattern INSTRUMENTAL_PATTERN = Pattern.compile(
            "(?i)\\b(instrumental|backing\\s*track|no\\s*vocals)\\b"
    );
    private static final Pattern COVER_PATTERN = Pattern.compile(
            "(?i)\\b(cover\\s*by|piano\\s*cover|guitar\\s*cover|vocal\\s*cover|acoustic\\s*cover|drum\\s*cover|\\(.*cover.*\\)|\\[.*cover.*\\])\\b"
    );
    private static final Pattern REMASTERED_PATTERN = Pattern.compile(
            "(?i)\\b(remaster(?:ed)?)\\b"
    );
    private static final Pattern RADIO_EDIT_PATTERN = Pattern.compile(
            "(?i)\\b(radio\\s*edit|clean\\s*version|\\(clean\\)|\\[clean\\])\\b"
    );

    public VersionType detectPrimaryVersion(String title, String descriptionOrContext) {
        String combined = ((title != null ? title : "") + " " + (descriptionOrContext != null ? descriptionOrContext : "")).trim();
        Set<VersionType> tags = detectAllVersions(combined);
        if (tags.contains(VersionType.KARAOKE)) {
            return VersionType.KARAOKE;
        }
        if (tags.contains(VersionType.FAN_UPLOAD)) {
            return VersionType.FAN_UPLOAD;
        }
        if (tags.contains(VersionType.COVER)) {
            return VersionType.COVER;
        }
        if (tags.contains(VersionType.INSTRUMENTAL)) {
            return VersionType.INSTRUMENTAL;
        }
        if (tags.contains(VersionType.REMIX)) {
            return VersionType.REMIX;
        }
        if (tags.contains(VersionType.LIVE)) {
            return VersionType.LIVE;
        }
        if (tags.contains(VersionType.ACOUSTIC)) {
            return VersionType.ACOUSTIC;
        }
        if (tags.contains(VersionType.REMASTERED)) {
            return VersionType.REMASTERED;
        }
        if (tags.contains(VersionType.RADIO_EDIT)) {
            return VersionType.RADIO_EDIT;
        }
        return VersionType.STUDIO;
    }

    public Set<VersionType> detectAllVersions(String text) {
        EnumSet<VersionType> versions = EnumSet.noneOf(VersionType.class);
        if (text == null || text.isBlank()) {
            return versions;
        }
        if (KARAOKE_PATTERN.matcher(text).find()) {
            versions.add(VersionType.KARAOKE);
        }
        if (FAN_UPLOAD_PATTERN.matcher(text).find()) {
            versions.add(VersionType.FAN_UPLOAD);
        }
        if (COVER_PATTERN.matcher(text).find()) {
            versions.add(VersionType.COVER);
        }
        if (INSTRUMENTAL_PATTERN.matcher(text).find()) {
            versions.add(VersionType.INSTRUMENTAL);
        }
        if (REMIX_PATTERN.matcher(text).find()) {
            versions.add(VersionType.REMIX);
        }
        if (LIVE_PATTERN.matcher(text).find()) {
            versions.add(VersionType.LIVE);
        }
        if (ACOUSTIC_PATTERN.matcher(text).find()) {
            versions.add(VersionType.ACOUSTIC);
        }
        if (REMASTERED_PATTERN.matcher(text).find()) {
            versions.add(VersionType.REMASTERED);
        }
        if (RADIO_EDIT_PATTERN.matcher(text).find()) {
            versions.add(VersionType.RADIO_EDIT);
        }
        return versions;
    }

    public boolean indicatesCleanVersion(String text) {
        if (text == null) {
            return false;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        return lower.contains("(clean)")
                || lower.contains("[clean]")
                || lower.contains("clean version")
                || lower.contains("clean edit");
    }

    public String normalizeTitleForComparison(String rawTitle) {
        if (rawTitle == null) {
            return "";
        }
        String cleaned = VIDEO_NOISE_BRACKETS.matcher(rawTitle).replaceAll(" ");
        cleaned = VERSION_BRACKET_REMAINDER.matcher(cleaned).replaceAll(" ");
        cleaned = TRAILING_NOISE.matcher(cleaned).replaceAll(" ");
        cleaned = FEATURING_PATTERN.matcher(cleaned).replaceAll(" ");
        return normalizeText(cleaned);
    }

    public String extractCandidateSongTitle(String youtubeTitle, String artistName) {
        String normalizedTitle = normalizeTitleForComparison(youtubeTitle);
        String normalizedArtist = normalizeText(artistName);
        if (!normalizedArtist.isBlank() && youtubeTitle != null && youtubeTitle.contains(" - ")) {
            String[] parts = youtubeTitle.split("\\s+-\\s+", 2);
            if (parts.length == 2) {
                String left = normalizeText(parts[0]);
                String right = normalizeTitleForComparison(parts[1]);
                if (left.contains(normalizedArtist) || normalizedArtist.contains(left)) {
                    return right;
                }
            }
        }
        return normalizedTitle;
    }

    public String normalizeText(String input) {
        if (input == null || input.isBlank()) {
            return "";
        }
        String decomposed = Normalizer.normalize(input, Normalizer.Form.NFKD);
        String noAccents = COMBINING_DIACRITICS.matcher(decomposed).replaceAll("");
        String lower = noAccents.toLowerCase(Locale.ROOT).replace('&', ' ');
        String alnum = NON_ALNUM.matcher(lower).replaceAll(" ");
        return MULTI_SPACE.matcher(alnum).replaceAll(" ").trim();
    }
}
