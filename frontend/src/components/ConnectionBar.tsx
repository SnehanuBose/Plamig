import { CheckCircle2, Link2, LogOut } from 'lucide-react';
import type { ConnectedPlatform, PlatformType } from '../types/api';

interface ConnectionBarProps {
  connectedAccounts: ConnectedPlatform[];
  onConnect: (platform: 'spotify' | 'google') => void;
  onDisconnect: (platform: PlatformType) => void;
  busyPlatform: PlatformType | null;
}

export function ConnectionBar({
  connectedAccounts,
  onConnect,
  onDisconnect,
  busyPlatform,
}: ConnectionBarProps) {
  const spotify = connectedAccounts.find((a) => a.platform === 'SPOTIFY');
  const youtube = connectedAccounts.find((a) => a.platform === 'YOUTUBE_MUSIC');

  return (
    <section aria-labelledby="connections-heading" className="grid gap-4 sm:grid-cols-2">
      <h2 id="connections-heading" className="sr-only">
        Connected streaming accounts
      </h2>

      {/* Spotify connection card */}
      <div className="flex items-center justify-between gap-4 rounded-xl border border-zinc-800 bg-zinc-900/80 p-4">
        <div className="min-w-0">
          <div className="flex items-center gap-2">
            <span className="inline-block h-2.5 w-2.5 rounded-full bg-emerald-500" aria-hidden="true" />
            <span className="text-sm font-semibold text-zinc-100">Spotify</span>
            {spotify && (
              <span className="inline-flex items-center gap-1 rounded-full bg-emerald-500/15 px-2 py-0.5 text-xs font-medium text-emerald-300">
                <CheckCircle2 className="h-3.5 w-3.5" aria-hidden="true" />
                Connected
              </span>
            )}
          </div>
          <p className="mt-1 truncate text-xs text-zinc-400">
            {spotify
              ? `Signed in as ${spotify.displayName ?? spotify.platformUserId}`
              : 'Connect to read your owned or collaborative playlists'}
          </p>
        </div>

        {spotify ? (
          <button
            type="button"
            disabled={busyPlatform === 'SPOTIFY'}
            onClick={() => onDisconnect('SPOTIFY')}
            className="inline-flex shrink-0 items-center gap-1.5 rounded-lg border border-zinc-700 bg-zinc-800 px-3 py-2 text-xs font-medium text-zinc-200 transition hover:bg-zinc-700 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-emerald-400 disabled:opacity-50"
          >
            <LogOut className="h-3.5 w-3.5" aria-hidden="true" />
            Disconnect
          </button>
        ) : (
          <button
            type="button"
            onClick={() => onConnect('spotify')}
            className="inline-flex shrink-0 items-center gap-1.5 rounded-lg bg-emerald-500 px-3.5 py-2 text-xs font-semibold text-zinc-950 transition hover:bg-emerald-400 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-emerald-400"
          >
            <Link2 className="h-3.5 w-3.5" aria-hidden="true" />
            Connect Spotify
          </button>
        )}
      </div>

      {/* Google / YouTube Music connection card */}
      <div className="flex items-center justify-between gap-4 rounded-xl border border-zinc-800 bg-zinc-900/80 p-4">
        <div className="min-w-0">
          <div className="flex items-center gap-2">
            <span className="inline-block h-2.5 w-2.5 rounded-full bg-rose-500" aria-hidden="true" />
            <span className="text-sm font-semibold text-zinc-100">YouTube Music (Google)</span>
            {youtube && (
              <span className="inline-flex items-center gap-1 rounded-full bg-emerald-500/15 px-2 py-0.5 text-xs font-medium text-emerald-300">
                <CheckCircle2 className="h-3.5 w-3.5" aria-hidden="true" />
                Connected
              </span>
            )}
          </div>
          <p className="mt-1 truncate text-xs text-zinc-400">
            {youtube
              ? `Channel: ${youtube.channelTitle ?? youtube.displayName ?? youtube.platformUserId}`
              : 'Connect Google to search tracks & create YTM playlists'}
          </p>
        </div>

        {youtube ? (
          <button
            type="button"
            disabled={busyPlatform === 'YOUTUBE_MUSIC'}
            onClick={() => onDisconnect('YOUTUBE_MUSIC')}
            className="inline-flex shrink-0 items-center gap-1.5 rounded-lg border border-zinc-700 bg-zinc-800 px-3 py-2 text-xs font-medium text-zinc-200 transition hover:bg-zinc-700 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-emerald-400 disabled:opacity-50"
          >
            <LogOut className="h-3.5 w-3.5" aria-hidden="true" />
            Disconnect
          </button>
        ) : (
          <button
            type="button"
            onClick={() => onConnect('google')}
            className="inline-flex shrink-0 items-center gap-1.5 rounded-lg bg-zinc-100 px-3.5 py-2 text-xs font-semibold text-zinc-950 transition hover:bg-white focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-emerald-400"
          >
            <Link2 className="h-3.5 w-3.5" aria-hidden="true" />
            Connect Google
          </button>
        )}
      </div>
    </section>
  );
}
