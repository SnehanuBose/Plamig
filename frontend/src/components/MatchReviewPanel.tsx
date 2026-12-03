import { useState } from 'react';
import { AlertTriangle, CheckCircle2, Play, SlidersHorizontal } from 'lucide-react';
import type { ScoredCandidate, TrackMatch } from '../types/api';
import { formatConfidence, formatDurationMs } from '../utils/format';
import { ManualMatchDialog } from './ManualMatchDialog';

interface MatchReviewPanelProps {
  matches: TrackMatch[];
  canExecute: boolean;
  isExecuting: boolean;
  onExecuteTransfer: () => void;
  onSelectCandidate: (trackMatchId: string, candidate: ScoredCandidate) => Promise<void>;
  onSkipTrack: (trackMatchId: string) => Promise<void>;
  onCustomSearch: (trackMatchId: string, query: string) => Promise<ScoredCandidate[]>;
}

type FilterTab = 'NEEDS_ATTENTION' | 'ALL';

export function MatchReviewPanel({
  matches,
  canExecute,
  isExecuting,
  onExecuteTransfer,
  onSelectCandidate,
  onSkipTrack,
  onCustomSearch,
}: MatchReviewPanelProps) {
  const [filter, setFilter] = useState<FilterTab>('ALL');
  const [activeMatch, setActiveMatch] = useState<TrackMatch | null>(null);

  const needsAttentionCount = matches.filter(
    (m) => m.matchStatus === 'MANUAL_REVIEW_REQUIRED' || m.matchStatus === 'UNMATCHED'
  ).length;

  const visibleMatches =
    filter === 'NEEDS_ATTENTION'
      ? matches.filter((m) => m.matchStatus === 'MANUAL_REVIEW_REQUIRED' || m.matchStatus === 'UNMATCHED')
      : matches;

  return (
    <section
      aria-labelledby="review-heading"
      className="rounded-xl border border-zinc-800 bg-zinc-900/70 p-5"
    >
      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h2 id="review-heading" className="text-base font-semibold text-zinc-100">
            Track Matching &amp; Review
          </h2>
          <p className="text-xs text-zinc-400">
            {needsAttentionCount > 0
              ? `${needsAttentionCount} track(s) need confirmation or manual selection before creating the YouTube Music playlist.`
              : 'All tracks are matched or resolved. Confirm to create your YouTube Music playlist.'}
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <div className="inline-flex rounded-lg border border-zinc-800 bg-zinc-950 p-0.5 text-xs">
            <button
              type="button"
              onClick={() => setFilter('ALL')}
              className={`rounded-md px-2.5 py-1 font-medium ${
                filter === 'ALL' ? 'bg-zinc-800 text-zinc-100' : 'text-zinc-400 hover:text-zinc-200'
              }`}
            >
              All ({matches.length})
            </button>
            <button
              type="button"
              onClick={() => setFilter('NEEDS_ATTENTION')}
              className={`rounded-md px-2.5 py-1 font-medium ${
                filter === 'NEEDS_ATTENTION'
                  ? 'bg-zinc-800 text-zinc-100'
                  : 'text-zinc-400 hover:text-zinc-200'
              }`}
            >
              Needs Review ({needsAttentionCount})
            </button>
          </div>

          <button
            type="button"
            disabled={!canExecute || isExecuting}
            onClick={onExecuteTransfer}
            className="inline-flex items-center gap-1.5 rounded-lg bg-emerald-500 px-4 py-2 text-xs font-semibold text-zinc-950 transition hover:bg-emerald-400 disabled:cursor-not-allowed disabled:opacity-50"
          >
            <Play className="h-3.5 w-3.5" aria-hidden="true" />
            {isExecuting ? 'Creating Playlist...' : 'Create Playlist & Transfer'}
          </button>
        </div>
      </div>

      <div
        tabIndex={0}
        role="region"
        aria-labelledby="match-table-caption"
        className="table-wrapper mt-4 rounded-lg border border-zinc-800"
      >
        <table className="playlist-table text-left text-sm">
          <caption id="match-table-caption" className="sr-only">
            Track matching results and confidence scores
          </caption>
          <thead className="border-b border-zinc-800 text-xs uppercase tracking-wider text-zinc-400">
            <tr>
              <th scope="col" className="px-3 py-2.5 w-10">#</th>
              <th scope="col" className="px-3 py-2.5">Source Track</th>
              <th scope="col" className="px-3 py-2.5">Matched YouTube Track</th>
              <th scope="col" className="px-3 py-2.5">Confidence</th>
              <th scope="col" className="px-3 py-2.5 text-right">Action</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-zinc-800/70">
            {visibleMatches.map((m) => (
              <tr key={m.id} className="hover:bg-zinc-800/35">
                <td data-label="#" className="px-3 py-2.5 text-xs text-zinc-500">
                  {m.positionIndex + 1}
                </td>
                <td data-label="Source" className="px-3 py-2.5">
                  <div className="font-medium text-zinc-100">{m.title}</div>
                  <div className="text-xs text-zinc-400">
                    {m.primaryArtist} · <span className="tabular-nums">{formatDurationMs(m.durationMs)}</span>
                  </div>
                </td>
                <td data-label="Match" className="px-3 py-2.5">
                  {m.selectedDestinationTitle ? (
                    <div>
                      <div className="flex flex-wrap items-center gap-1.5 font-medium text-zinc-100">
                        <span>{m.selectedDestinationTitle}</span>
                        {m.selectedArtTrack && (
                          <span className="rounded bg-emerald-500/15 px-1.5 py-0.5 text-[10px] font-semibold uppercase text-emerald-300">
                            Art Track
                          </span>
                        )}
                      </div>
                      <div className="text-xs text-zinc-400">
                        {m.selectedDestinationArtist} ·{' '}
                        <span className="tabular-nums">
                          {formatDurationMs(m.selectedDestinationDurationMs)}
                        </span>
                      </div>
                    </div>
                  ) : m.matchStatus === 'MANUAL_REVIEW_REQUIRED' && m.candidates.length > 0 ? (
                    <div className="text-xs text-amber-300">
                      Suggested: {m.candidates[0].title} ({formatConfidence(m.candidates[0].confidenceScore)})
                    </div>
                  ) : (
                    <span className="text-xs text-zinc-500">
                      {m.sourceUnavailableReason ?? 'No automatic match selected'}
                    </span>
                  )}
                </td>
                <td data-label="Confidence" className="px-3 py-2.5">
                  <MatchStatusBadge status={m.matchStatus} score={m.confidenceScore} />
                </td>
                <td data-label="Action" className="px-3 py-2.5 text-right">
                  {m.playableSource ? (
                    <button
                      type="button"
                      onClick={() => setActiveMatch(m)}
                      className="inline-flex items-center gap-1 rounded-lg border border-zinc-700 bg-zinc-800 px-2.5 py-1.5 text-xs font-medium text-zinc-200 hover:bg-zinc-700"
                    >
                      <SlidersHorizontal className="h-3.5 w-3.5" aria-hidden="true" />
                      {m.matchStatus === 'MANUAL_REVIEW_REQUIRED' || m.matchStatus === 'UNMATCHED'
                        ? 'Choose'
                        : 'Edit'}
                    </button>
                  ) : (
                    <span className="text-xs text-zinc-500">Unavailable</span>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      <ManualMatchDialog
        trackMatch={activeMatch}
        onClose={() => setActiveMatch(null)}
        onSelectCandidate={onSelectCandidate}
        onSkipTrack={onSkipTrack}
        onCustomSearch={onCustomSearch}
      />
    </section>
  );
}

function MatchStatusBadge({ status, score }: { status: TrackMatch['matchStatus']; score: number }) {
  switch (status) {
    case 'AUTO_MATCHED':
    case 'MANUALLY_SELECTED':
      return (
        <span className="inline-flex items-center gap-1 rounded-full bg-emerald-500/15 px-2.5 py-0.5 text-xs font-medium text-emerald-300">
          <CheckCircle2 className="h-3.5 w-3.5" aria-hidden="true" />
          {formatConfidence(score)}
        </span>
      );
    case 'MANUAL_REVIEW_REQUIRED':
      return (
        <span className="inline-flex items-center gap-1 rounded-full bg-amber-500/15 px-2.5 py-0.5 text-xs font-medium text-amber-300">
          <AlertTriangle className="h-3.5 w-3.5" aria-hidden="true" />
          Review ({formatConfidence(score)})
        </span>
      );
    case 'SKIPPED':
      return (
        <span className="inline-flex rounded-full bg-zinc-800 px-2.5 py-0.5 text-xs font-medium text-zinc-400">
          Skipped
        </span>
      );
    default:
      return (
        <span className="inline-flex rounded-full bg-rose-500/15 px-2.5 py-0.5 text-xs font-medium text-rose-300">
          Unmatched
        </span>
      );
  }
}
