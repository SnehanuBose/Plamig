import { useEffect, useRef, useState } from 'react';
import type { FormEvent } from 'react';
import { Check, Search, X } from 'lucide-react';
import type { ScoredCandidate, TrackMatch } from '../types/api';
import { formatConfidence, formatDurationMs } from '../utils/format';

interface ManualMatchDialogProps {
  trackMatch: TrackMatch | null;
  onClose: () => void;
  onSelectCandidate: (trackMatchId: string, candidate: ScoredCandidate) => Promise<void>;
  onSkipTrack: (trackMatchId: string) => Promise<void>;
  onCustomSearch: (trackMatchId: string, query: string) => Promise<ScoredCandidate[]>;
}

export function ManualMatchDialog(props: ManualMatchDialogProps) {
  const dialogRef = useRef<HTMLDialogElement>(null);

  useEffect(() => {
    const dialog = dialogRef.current;
    if (!dialog) return;
    if (props.trackMatch) {
      if (!dialog.open) {
        dialog.showModal();
      }
    } else if (dialog.open) {
      dialog.close();
    }
  }, [props.trackMatch]);

  const handleClose = () => {
    dialogRef.current?.close();
    props.onClose();
  };

  return (
    <dialog
      ref={dialogRef}
      closedby="any"
      aria-labelledby="manual-match-heading"
      onCancel={(e) => {
        e.preventDefault();
        handleClose();
      }}
      className="m-auto w-full max-w-2xl rounded-xl border border-zinc-800 bg-zinc-900 p-0 text-zinc-100 shadow-2xl"
    >
      {props.trackMatch && (
        <ManualMatchDialogBody
          key={props.trackMatch.id}
          trackMatch={props.trackMatch}
          onClose={handleClose}
          onSelectCandidate={props.onSelectCandidate}
          onSkipTrack={props.onSkipTrack}
          onCustomSearch={props.onCustomSearch}
        />
      )}
    </dialog>
  );
}

interface ManualMatchDialogBodyProps {
  trackMatch: TrackMatch;
  onClose: () => void;
  onSelectCandidate: (trackMatchId: string, candidate: ScoredCandidate) => Promise<void>;
  onSkipTrack: (trackMatchId: string) => Promise<void>;
  onCustomSearch: (trackMatchId: string, query: string) => Promise<ScoredCandidate[]>;
}

function ManualMatchDialogBody({
  trackMatch,
  onClose,
  onSelectCandidate,
  onSkipTrack,
  onCustomSearch,
}: ManualMatchDialogBodyProps) {
  const [searchQuery, setSearchQuery] = useState(
    () => `${trackMatch.title} ${trackMatch.primaryArtist}`.trim()
  );
  const [candidates, setCandidates] = useState<ScoredCandidate[]>(
    () => trackMatch.candidates ?? []
  );
  const [searching, setSearching] = useState(false);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const handleSearch = async (e: FormEvent) => {
    e.preventDefault();
    if (!searchQuery.trim()) return;
    setSearching(true);
    setError(null);
    try {
      const updated = await onCustomSearch(trackMatch.id, searchQuery.trim());
      setCandidates(updated);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Search failed.');
    } finally {
      setSearching(false);
    }
  };

  const handleSelect = async (candidate: ScoredCandidate) => {
    setSaving(true);
    setError(null);
    try {
      await onSelectCandidate(trackMatch.id, candidate);
      onClose();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to save selection.');
    } finally {
      setSaving(false);
    }
  };

  const handleSkip = async () => {
    setSaving(true);
    setError(null);
    try {
      await onSkipTrack(trackMatch.id);
      onClose();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to skip track.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="p-5">
      <div className="flex items-start justify-between gap-4 border-b border-zinc-800 pb-4">
        <div>
          <h1 id="manual-match-heading" className="text-lg font-semibold text-zinc-100">
            Select Destination Match
          </h1>
          <p className="mt-1 text-sm text-zinc-300">
            Original: <span className="font-medium text-white">{trackMatch.title}</span> —{' '}
            {trackMatch.primaryArtist}
            {trackMatch.albumName ? ` (${trackMatch.albumName})` : ''} ·{' '}
            <span className="tabular-nums text-zinc-400">{formatDurationMs(trackMatch.durationMs)}</span>
          </p>
        </div>
        <button
          type="button"
          onClick={onClose}
          aria-label="Close dialog"
          className="rounded-lg p-1.5 text-zinc-400 hover:bg-zinc-800 hover:text-zinc-100 focus-visible:outline-2 focus-visible:outline-emerald-400"
        >
          <X className="h-5 w-5" aria-hidden="true" />
        </button>
      </div>

      <div role="search" className="mt-4 block">
        <form onSubmit={handleSearch} className="flex flex-col gap-2 sm:flex-row">
          <div className="flex-1">
            <label htmlFor="manual-search-input" className="sr-only">
              Search YouTube Music tracks
            </label>
            <input
              id="manual-search-input"
              type="search"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              autoFocus
              autoCorrect="off"
              autoCapitalize="none"
              spellCheck={false}
              placeholder="Search title, artist, or version..."
              className="w-full rounded-lg border border-zinc-700 bg-zinc-950 px-3 py-2 text-sm text-zinc-100 placeholder:text-zinc-500 focus:border-emerald-500 focus:outline-none"
            />
          </div>
          <button
            type="submit"
            disabled={searching || !searchQuery.trim()}
            className="inline-flex items-center justify-center gap-1.5 rounded-lg border border-zinc-700 bg-zinc-800 px-4 py-2 text-sm font-medium text-zinc-100 hover:bg-zinc-700 disabled:opacity-50"
          >
            <Search className="h-4 w-4" aria-hidden="true" />
            {searching ? 'Searching...' : 'Search'}
          </button>
        </form>
      </div>

      {error && (
        <p className="mt-3 rounded-lg border border-rose-500/30 bg-rose-500/10 px-3 py-2 text-xs text-rose-200">
          {error}
        </p>
      )}

      <div className="mt-4 max-h-80 space-y-2.5 overflow-y-auto pr-1">
        {candidates.length === 0 ? (
          <p className="rounded-lg border border-zinc-800 bg-zinc-950/60 p-4 text-center text-sm text-zinc-400">
            No candidates found. Try adjusting your search keywords or skip this track.
          </p>
        ) : (
          candidates.map((candidate) => (
            <div
              key={candidate.destinationTrackId}
              className="flex flex-col justify-between gap-3 rounded-lg border border-zinc-800 bg-zinc-950/70 p-3 sm:flex-row sm:items-center"
            >
              <div className="min-w-0">
                <div className="flex flex-wrap items-center gap-2">
                  <span className="truncate font-medium text-zinc-100">{candidate.title}</span>
                  {candidate.artTrack && (
                    <span className="rounded bg-emerald-500/15 px-1.5 py-0.5 text-[10px] font-semibold uppercase text-emerald-300">
                      Art Track
                    </span>
                  )}
                  <span className="rounded bg-zinc-800 px-1.5 py-0.5 text-[10px] font-medium text-zinc-300">
                    {candidate.detectedVersion}
                  </span>
                  <span className="text-xs font-medium text-zinc-300 tabular-nums">
                    {formatConfidence(candidate.confidenceScore)}
                  </span>
                </div>
                <p className="mt-0.5 text-xs text-zinc-400">
                  {candidate.artistOrChannel}
                  {candidate.albumHint ? ` · ${candidate.albumHint}` : ''} ·{' '}
                  <span className="tabular-nums">{formatDurationMs(candidate.durationMs)}</span>
                </p>
                {candidate.warnings && candidate.warnings.length > 0 && (
                  <p className="mt-1 text-xs text-amber-300">{candidate.warnings.join(' · ')}</p>
                )}
              </div>

              <button
                type="button"
                disabled={saving}
                onClick={() => handleSelect(candidate)}
                className="inline-flex shrink-0 items-center gap-1.5 rounded-lg bg-emerald-500 px-3 py-1.5 text-xs font-semibold text-zinc-950 hover:bg-emerald-400 disabled:opacity-50"
              >
                <Check className="h-3.5 w-3.5" aria-hidden="true" />
                Use Match
              </button>
            </div>
          ))
        )}
      </div>

      <div className="mt-4 flex items-center justify-between border-t border-zinc-800 pt-4">
        <button
          type="button"
          disabled={saving}
          onClick={handleSkip}
          className="rounded-lg border border-zinc-700 bg-zinc-800 px-3.5 py-2 text-xs font-medium text-zinc-300 hover:bg-zinc-700 disabled:opacity-50"
        >
          Skip This Track
        </button>
        <button
          type="button"
          onClick={onClose}
          className="rounded-lg px-3.5 py-2 text-xs font-medium text-zinc-400 hover:text-zinc-200"
        >
          Cancel
        </button>
      </div>
    </div>
  );
}
