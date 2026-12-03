export function formatDurationMs(durationMs: number | null | undefined): string {
  if (!durationMs || durationMs <= 0) {
    return '--:--';
  }
  const totalSeconds = Math.round(durationMs / 1000);
  const minutes = Math.floor(totalSeconds / 60);
  const seconds = totalSeconds % 60;
  return `${minutes}:${seconds.toString().padStart(2, '0')}`;
}

export function validateSpotifyPlaylistInput(value: string): string | null {
  const trimmed = value.trim();
  if (!trimmed) {
    return 'Enter a Spotify playlist URL or 22-character playlist ID.';
  }
  const urlPattern =
    /^(?:https?:\/\/open\.spotify\.com\/(?:intl-[a-zA-Z-]+\/)?playlist\/|spotify:playlist:)([A-Za-z0-9]{22})(?:[?/#].*)?$/;
  const rawPattern = /^[A-Za-z0-9]{22}$/;
  if (!urlPattern.test(trimmed) && !rawPattern.test(trimmed)) {
    return 'Expected a Spotify playlist URL (e.g. https://open.spotify.com/playlist/...) or URI.';
  }
  return null;
}

export function formatConfidence(score: number): string {
  return `${Math.round(score * 100)}%`;
}
