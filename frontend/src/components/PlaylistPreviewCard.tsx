import { ArrowRight, Disc3, Lock, Globe } from 'lucide-react';
import type { PlaylistPreviewResponse } from '../types/api';
import { formatDurationMs } from '../utils/format';

interface PlaylistPreviewCardProps {
  preview: PlaylistPreviewResponse;
  destinationPublic: boolean;
  onDestinationPublicChange: (isPublic: boolean) => void;
  onStartTransfer: () => void;
  isStarting: boolean;
  canTransfer: boolean;
}

export function PlaylistPreviewCard({
  preview,
  destinationPublic,
  onDestinationPublicChange,
  onStartTransfer,
  isStarting,
  canTransfer,
}: PlaylistPreviewCardProps) {
  return (
    <section
      aria-labelledby="preview-heading"
      className="rounded-xl border border-zinc-800 bg-zinc-900/70 p-5"
    >
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div className="flex items-center gap-4 min-w-0">
          {preview.imageUrl ? (
            <img
              src={preview.imageUrl}
              alt={`${preview.name} cover artwork`}
              className="h-20 w-20 shrink-0 rounded-lg border border-zinc-800 object-cover"
            />
          ) : (
            <div className="flex h-20 w-20 shrink-0 items-center justify-center rounded-lg border border-zinc-800 bg-zinc-800 text-zinc-400">
              <Disc3 className="h-8 w-8" aria-hidden="true" />
            </div>
          )}

          <div className="min-w-0">
            <div className="flex flex-wrap items-center gap-2">
              <span className="rounded bg-emerald-500/15 px-2 py-0.5 text-xs font-medium text-emerald-300">
                {preview.sourcePlatform}
              </span>
              <span className="text-xs text-zinc-400">
                {preview.totalTracks} tracks ({preview.playableTracks} playable
                {preview.unavailableTracks > 0 ? `, ${preview.unavailableTracks} unavailable` : ''})
              </span>
            </div>
            <h2 id="preview-heading" className="mt-1 truncate text-xl font-semibold text-zinc-100">
              {preview.name}
            </h2>
            {preview.ownerDisplayName && (
              <p className="text-xs text-zinc-400">By {preview.ownerDisplayName}</p>
            )}
          </div>
        </div>

        <div className="flex flex-wrap items-center gap-3">
          <label className="inline-flex cursor-pointer items-center gap-2 rounded-lg border border-zinc-800 bg-zinc-950/60 px-3 py-2 text-xs text-zinc-300">
            <input
              type="checkbox"
              checked={destinationPublic}
              onChange={(e) => onDestinationPublicChange(e.target.checked)}
              className="h-4 w-4 rounded border-zinc-700 bg-zinc-900"
            />
            {destinationPublic ? (
              <span className="inline-flex items-center gap-1">
                <Globe className="h-3.5 w-3.5 text-zinc-400" aria-hidden="true" /> Public playlist
              </span>
            ) : (
              <span className="inline-flex items-center gap-1">
                <Lock className="h-3.5 w-3.5 text-zinc-400" aria-hidden="true" /> Private playlist
              </span>
            )}
          </label>

          <button
            type="button"
            disabled={isStarting || !canTransfer || preview.totalTracks === 0}
            onClick={onStartTransfer}
            className="inline-flex items-center gap-2 rounded-lg bg-emerald-500 px-4 py-2.5 text-sm font-semibold text-zinc-950 transition hover:bg-emerald-400 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-emerald-400 disabled:cursor-not-allowed disabled:opacity-50"
          >
            {isStarting ? 'Starting match...' : 'Transfer Playlist'}
            <ArrowRight className="h-4 w-4" aria-hidden="true" />
          </button>
        </div>
      </div>

      {!canTransfer && (
        <p className="mt-3 rounded-lg border border-amber-500/30 bg-amber-500/10 px-3 py-2 text-xs text-amber-200">
          Connect your Google account above before starting the transfer to YouTube Music.
        </p>
      )}

      <div
        tabIndex={0}
        role="region"
        aria-labelledby="preview-table-caption"
        className="table-wrapper mt-4 rounded-lg border border-zinc-800"
      >
        <table className="playlist-table text-left text-sm">
          <caption id="preview-table-caption" className="sr-only">
            Preview of tracks in {preview.name}
          </caption>
          <thead className="border-b border-zinc-800 text-xs uppercase tracking-wider text-zinc-400">
            <tr>
              <th scope="col" className="px-3 py-2.5 w-12">#</th>
              <th scope="col" className="px-3 py-2.5">Track</th>
              <th scope="col" className="px-3 py-2.5">Artist</th>
              <th scope="col" className="px-3 py-2.5">Album</th>
              <th scope="col" className="px-3 py-2.5 text-right">Duration</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-zinc-800/70">
            {preview.tracks.map((track) => (
              <tr key={`${track.positionIndex}-${track.sourceTrackId}`} className="hover:bg-zinc-800/40">
                <td data-label="#" className="px-3 py-2 text-xs text-zinc-500">
                  {track.positionIndex + 1}
                </td>
                <td data-label="Track" className="px-3 py-2 font-medium text-zinc-100">
                  <div className="flex flex-wrap items-center gap-2">
                    <span>{track.title}</span>
                    {track.explicit && (
                      <span className="rounded bg-zinc-800 px-1.5 py-0.5 text-[10px] font-semibold uppercase text-zinc-300">
                        E
                      </span>
                    )}
                    {!track.playable && (
                      <span className="rounded bg-amber-500/15 px-1.5 py-0.5 text-[10px] font-medium text-amber-300">
                        {track.unavailableReason ?? 'Unavailable'}
                      </span>
                    )}
                  </div>
                </td>
                <td data-label="Artist" className="px-3 py-2 text-zinc-300">
                  {[track.primaryArtist, ...track.additionalArtists].filter(Boolean).join(', ')}
                </td>
                <td data-label="Album" className="px-3 py-2 text-zinc-400">
                  {track.albumName ?? '—'}
                </td>
                <td data-label="Duration" className="px-3 py-2 text-right text-xs text-zinc-400 tabular-nums">
                  {formatDurationMs(track.durationMs)}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </section>
  );
}
