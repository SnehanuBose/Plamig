import { CheckCircle2, Download, ExternalLink, RefreshCw } from 'lucide-react';
import { api } from '../api/client';
import type { TransferResultsResponse } from '../types/api';

interface TransferResultsCardProps {
  results: TransferResultsResponse;
  onRetry: () => void;
  isRetrying: boolean;
}

export function TransferResultsCard({ results, onRetry, isRetrying }: TransferResultsCardProps) {
  const canRetry =
    results.status === 'COMPLETED_WITH_PARTIAL_FAILURES' ||
    results.status === 'PAUSED_QUOTA_EXCEEDED' ||
    results.status === 'FAILED';

  return (
    <section
      aria-labelledby="results-heading"
      className="rounded-xl border border-zinc-800 bg-zinc-900/70 p-5"
    >
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <div className="flex items-center gap-2">
            <CheckCircle2 className="h-5 w-5 text-emerald-400" aria-hidden="true" />
            <h2 id="results-heading" className="text-lg font-semibold text-zinc-100">
              Transfer Summary — {results.sourcePlaylistName}
            </h2>
          </div>
          <p className="mt-1 text-xs text-zinc-400">
            Status: <span className="font-medium text-zinc-200">{results.status.replaceAll('_', ' ')}</span>
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2.5">
          {results.destinationPlaylistUrl && (
            <a
              href={results.destinationPlaylistUrl}
              target="_blank"
              rel="noopener noreferrer"
              className="inline-flex items-center gap-1.5 rounded-lg bg-emerald-500 px-3.5 py-2 text-xs font-semibold text-zinc-950 transition hover:bg-emerald-400"
            >
              Open in YouTube Music
              <ExternalLink className="h-3.5 w-3.5" aria-hidden="true" />
            </a>
          )}

          {canRetry && (
            <button
              type="button"
              disabled={isRetrying}
              onClick={onRetry}
              className="inline-flex items-center gap-1.5 rounded-lg border border-amber-500/40 bg-amber-500/15 px-3.5 py-2 text-xs font-semibold text-amber-200 hover:bg-amber-500/25 disabled:opacity-50"
            >
              <RefreshCw className="h-3.5 w-3.5" aria-hidden="true" />
              {isRetrying ? 'Retrying...' : 'Retry Failed Tracks'}
            </button>
          )}

          <a
            href={api.getExportCsvUrl(results.transferJobId)}
            className="inline-flex items-center gap-1.5 rounded-lg border border-zinc-700 bg-zinc-800 px-3.5 py-2 text-xs font-medium text-zinc-200 hover:bg-zinc-700"
          >
            <Download className="h-3.5 w-3.5" aria-hidden="true" />
            Export CSV
          </a>
        </div>
      </div>

      <div className="mt-4 grid grid-cols-2 gap-3 sm:grid-cols-5">
        <Stat label="Total tracks" value={results.totalTracks} />
        <Stat label="Transferred" value={results.successfulTracks} color="text-emerald-400" />
        <Stat label="Unmatched" value={results.unmatchedTracks} color="text-amber-400" />
        <Stat label="Skipped" value={results.skippedTracks} color="text-zinc-300" />
        <Stat label="Failed" value={results.failedTracks} color="text-rose-400" />
      </div>

      <div
        tabIndex={0}
        role="region"
        aria-labelledby="results-table-caption"
        className="table-wrapper mt-4 rounded-lg border border-zinc-800"
      >
        <table className="playlist-table text-left text-sm">
          <caption id="results-table-caption" className="sr-only">
            Per-track transfer results
          </caption>
          <thead className="border-b border-zinc-800 text-xs uppercase tracking-wider text-zinc-400">
            <tr>
              <th scope="col" className="px-3 py-2.5 w-10">#</th>
              <th scope="col" className="px-3 py-2.5">Source Track</th>
              <th scope="col" className="px-3 py-2.5">Destination</th>
              <th scope="col" className="px-3 py-2.5">Status</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-zinc-800/70">
            {results.items.map((item) => (
              <tr key={item.id} className="hover:bg-zinc-800/35">
                <td data-label="#" className="px-3 py-2 text-xs text-zinc-500">
                  {item.positionIndex + 1}
                </td>
                <td data-label="Source" className="px-3 py-2">
                  <div className="font-medium text-zinc-100">{item.sourceTitle}</div>
                  <div className="text-xs text-zinc-400">{item.sourceArtist}</div>
                </td>
                <td data-label="Destination" className="px-3 py-2 text-xs">
                  {item.destinationUrl ? (
                    <a
                      href={item.destinationUrl}
                      target="_blank"
                      rel="noopener noreferrer"
                      className="text-emerald-400 hover:underline"
                    >
                      {item.destinationTitle ?? item.destinationTrackId}
                    </a>
                  ) : (
                    <span className="text-zinc-500">{item.errorMessage ?? '—'}</span>
                  )}
                </td>
                <td data-label="Status" className="px-3 py-2 text-xs">
                  <span
                    className={`inline-flex rounded-full px-2 py-0.5 font-medium ${
                      item.status === 'TRANSFERRED'
                        ? 'bg-emerald-500/15 text-emerald-300'
                        : item.status === 'FAILED'
                          ? 'bg-rose-500/15 text-rose-300'
                          : 'bg-zinc-800 text-zinc-300'
                    }`}
                  >
                    {item.status}
                    {item.status === 'TRANSFERRED' && item.verified ? ' · Verified' : ''}
                  </span>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </section>
  );
}

function Stat({ label, value, color = 'text-zinc-100' }: { label: string; value: number; color?: string }) {
  return (
    <div className="rounded-lg border border-zinc-800 bg-zinc-950/60 p-3">
      <div className="text-xs text-zinc-400">{label}</div>
      <div className={`mt-1 text-lg font-semibold tabular-nums ${color}`}>{value}</div>
    </div>
  );
}
