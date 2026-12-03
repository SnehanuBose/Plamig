import { Loader2 } from 'lucide-react';
import type { TransferStatusSnapshot } from '../types/api';

interface TransferProgressCardProps {
  status: TransferStatusSnapshot;
}

export function TransferProgressCard({ status }: TransferProgressCardProps) {
  const pct =
    status.totalTracks > 0
      ? Math.min(100, Math.round((status.processedTracks / status.totalTracks) * 100))
      : 0;

  const isRunning =
    status.status === 'CREATED' ||
    status.status === 'EXTRACTING' ||
    status.status === 'MATCHING' ||
    status.status === 'TRANSFERRING' ||
    status.status === 'VERIFYING';

  return (
    <section
      aria-labelledby="progress-heading"
      aria-live="polite"
      className="rounded-xl border border-zinc-800 bg-zinc-900/70 p-5"
    >
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-2.5">
          {isRunning && <Loader2 className="h-4 w-4 animate-spin text-emerald-400" aria-hidden="true" />}
          <h2 id="progress-heading" className="text-base font-semibold text-zinc-100">
            Transfer Progress — {status.currentStage.replaceAll('_', ' ')}
          </h2>
        </div>
        <span className="rounded-full border border-zinc-700 bg-zinc-800 px-2.5 py-0.5 text-xs font-medium text-zinc-200">
          {status.status.replaceAll('_', ' ')}
        </span>
      </div>

      <div className="mt-4">
        <div className="mb-1.5 flex items-center justify-between text-xs text-zinc-400">
          <span>
            {status.currentTrackName
              ? `Processing: ${status.currentTrackName}`
              : `Processed ${status.processedTracks} of ${status.totalTracks} tracks`}
          </span>
          <span className="tabular-nums font-medium text-zinc-200">{pct}%</span>
        </div>
        <progress
          value={status.processedTracks}
          max={Math.max(1, status.totalTracks)}
          className="h-2.5 w-full overflow-hidden rounded-full bg-zinc-800 [&::-webkit-progress-bar]:bg-zinc-800 [&::-webkit-progress-value]:bg-emerald-500 [&::-moz-progress-bar]:bg-emerald-500"
        />
      </div>

      <div className="mt-4 grid grid-cols-2 gap-3 sm:grid-cols-4">
        <Metric label="Total tracks" value={status.totalTracks} />
        <Metric label="Matched (Auto/Confirmed)" value={status.highConfidenceCount} accent="text-emerald-400" />
        <Metric label="Needs manual review" value={status.manualRequiredCount} accent="text-amber-400" />
        <Metric label="Unmatched" value={status.unmatchedCount} accent="text-rose-400" />
      </div>

      {status.errorMessage && (
        <p className="mt-3 rounded-lg border border-rose-500/30 bg-rose-500/10 px-3 py-2 text-xs text-rose-200">
          {status.errorMessage}
        </p>
      )}
    </section>
  );
}

function Metric({ label, value, accent = 'text-zinc-100' }: { label: string; value: number; accent?: string }) {
  return (
    <div className="rounded-lg border border-zinc-800 bg-zinc-950/60 p-3">
      <div className="text-xs text-zinc-400">{label}</div>
      <div className={`mt-1 text-lg font-semibold tabular-nums ${accent}`}>{value}</div>
    </div>
  );
}
