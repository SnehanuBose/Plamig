import { useCallback, useEffect, useRef, useState } from 'react';
import type { FormEvent } from 'react';
import { ArrowRightLeft, Info, Music2 } from 'lucide-react';
import { api, ApiClientError } from './api/client';
import { ConnectionBar } from './components/ConnectionBar';
import { MatchReviewPanel } from './components/MatchReviewPanel';
import { PlaylistPreviewCard } from './components/PlaylistPreviewCard';
import { TransferProgressCard } from './components/TransferProgressCard';
import { TransferResultsCard } from './components/TransferResultsCard';
import type {
  AuthStatusResponse,
  PlatformType,
  PlaylistPreviewResponse,
  ScoredCandidate,
  TrackMatch,
  TransferResultsResponse,
  TransferStatusSnapshot,
} from './types/api';
import { validateSpotifyPlaylistInput } from './utils/format';

const POLLING_STATUSES = new Set(['CREATED', 'EXTRACTING', 'MATCHING', 'TRANSFERRING', 'VERIFYING']);

export function App() {
  const [authStatus, setAuthStatus] = useState<AuthStatusResponse | null>(null);
  const [sourcePlatform, setSourcePlatform] = useState<PlatformType>('SPOTIFY');
  const [destinationPlatform, setDestinationPlatform] = useState<PlatformType>('YOUTUBE_MUSIC');
  const [playlistUrl, setPlaylistUrl] = useState('');
  const [urlTouched, setUrlTouched] = useState(false);
  const [urlError, setUrlError] = useState<string | null>(null);
  const [destinationPublic, setDestinationPublic] = useState(false);

  const [preview, setPreview] = useState<PlaylistPreviewResponse | null>(null);
  const [activeJobId, setActiveJobId] = useState<string | null>(null);
  const [jobStatus, setJobStatus] = useState<TransferStatusSnapshot | null>(null);
  const [matches, setMatches] = useState<TrackMatch[]>([]);
  const [results, setResults] = useState<TransferResultsResponse | null>(null);

  const [busyPlatform, setBusyPlatform] = useState<PlatformType | null>(null);
  const [previewLoading, setPreviewLoading] = useState(false);
  const [startingTransfer, setStartingTransfer] = useState(false);
  const [executingTransfer, setExecutingTransfer] = useState(false);
  const [bannerError, setBannerError] = useState<string | null>(
    () => new URLSearchParams(window.location.search).get('authError')
  );
  const [liveNotice, setLiveNotice] = useState(() => {
    const connected = new URLSearchParams(window.location.search).get('connected');
    return connected ? `Connected ${connected} account.` : '';
  });

  const playlistInputRef = useRef<HTMLInputElement>(null);

  const loadAuthStatus = useCallback(async () => {
    try {
      const status = await api.getAuthStatus();
      setAuthStatus(status);
    } catch (err) {
      setBannerError(err instanceof Error ? err.message : 'Unable to reach backend server.');
    }
  }, []);

  useEffect(() => {
    let active = true;
    const params = new URLSearchParams(window.location.search);
    if (params.has('authError') || params.has('connected')) {
      window.history.replaceState({}, '', window.location.pathname);
    }
    api
      .getAuthStatus()
      .then((status) => {
        if (active) setAuthStatus(status);
      })
      .catch((err: unknown) => {
        if (active) {
          setBannerError(err instanceof Error ? err.message : 'Unable to reach backend server.');
        }
      });
    return () => {
      active = false;
    };
  }, []);

  const refreshTransferDetails = useCallback(async (jobId: string) => {
    const snap = await api.getTransferStatus(jobId);
    setJobStatus(snap);
    if (snap.status === 'AWAITING_REVIEW' || snap.status === 'PAUSED_QUOTA_EXCEEDED') {
      const fetchedMatches = await api.getTransferMatches(jobId);
      setMatches(fetchedMatches);
    }
    if (
      snap.status === 'COMPLETED' ||
      snap.status === 'COMPLETED_WITH_PARTIAL_FAILURES' ||
      snap.status === 'PAUSED_QUOTA_EXCEEDED' ||
      snap.status === 'FAILED'
    ) {
      if (snap.destinationPlaylistId || snap.status === 'FAILED') {
        const res = await api.getTransferResults(jobId);
        setResults(res);
      }
    }
  }, []);

  useEffect(() => {
    if (!activeJobId || !jobStatus || !POLLING_STATUSES.has(jobStatus.status)) {
      return;
    }
    const timer = window.setInterval(() => {
      void refreshTransferDetails(activeJobId);
    }, 1000);
    return () => window.clearInterval(timer);
  }, [activeJobId, jobStatus, refreshTransferDetails]);

  const connectedAccounts = authStatus?.connectedAccounts ?? [];
  const spotifyConnected = connectedAccounts.some((a) => a.platform === 'SPOTIFY');
  const youtubeConnected = connectedAccounts.some((a) => a.platform === 'YOUTUBE_MUSIC');

  const handleConnect = (platform: 'spotify' | 'google') => {
    window.location.assign(api.getOAuthConnectUrl(platform));
  };

  const handleDisconnect = async (platform: PlatformType) => {
    setBusyPlatform(platform);
    setBannerError(null);
    try {
      await api.disconnectPlatform(platform);
      await loadAuthStatus();
    } catch (err) {
      setBannerError(err instanceof Error ? err.message : 'Failed to disconnect account.');
    } finally {
      setBusyPlatform(null);
    }
  };

  const handlePreviewSubmit = async (e: FormEvent) => {
    e.preventDefault();
    setUrlTouched(true);
    const validationErr = validateSpotifyPlaylistInput(playlistUrl);
    if (validationErr) {
      setUrlError(validationErr);
      setLiveNotice(validationErr);
      playlistInputRef.current?.focus();
      return;
    }

    if (!spotifyConnected) {
      const msg = 'Connect your Spotify account first to load playlist tracks.';
      setBannerError(msg);
      return;
    }

    setPreviewLoading(true);
    setBannerError(null);
    setResults(null);
    setActiveJobId(null);
    setJobStatus(null);
    setMatches([]);
    try {
      const data = await api.previewPlaylist(sourcePlatform, playlistUrl.trim());
      setPreview(data);
      setLiveNotice(`Loaded ${data.name} with ${data.totalTracks} tracks.`);
    } catch (err) {
      setPreview(null);
      const message =
        err instanceof ApiClientError ? err.message : 'Could not fetch playlist preview.';
      setBannerError(message);
    } finally {
      setPreviewLoading(false);
    }
  };

  const handleStartTransfer = async () => {
    const validationErr = validateSpotifyPlaylistInput(playlistUrl);
    if (validationErr) {
      setUrlTouched(true);
      setUrlError(validationErr);
      playlistInputRef.current?.focus();
      return;
    }
    setStartingTransfer(true);
    setBannerError(null);
    setResults(null);
    try {
      const job = await api.startTransfer({
        sourcePlatform,
        destinationPlatform,
        playlistUrl: playlistUrl.trim(),
        destinationPublic,
        autoExecuteIfAllHighConfidence: false,
      });
      setActiveJobId(job.id);
      setJobStatus({
        id: job.id,
        status: job.status,
        currentStage: job.currentStage,
        currentTrackName: job.currentTrackName,
        processedTracks: job.processedTracks,
        totalTracks: job.totalTracks,
        highConfidenceCount: job.highConfidenceCount,
        manualRequiredCount: job.manualRequiredCount,
        unmatchedCount: job.unmatchedCount,
        successfulTracks: job.successfulTracks,
        failedTracks: job.failedTracks,
        skippedTracks: job.skippedTracks,
        destinationPlaylistId: job.destinationPlaylistId,
        destinationPlaylistUrl: job.destinationPlaylistUrl,
        errorMessage: job.errorMessage,
      });
      await refreshTransferDetails(job.id);
    } catch (err) {
      setBannerError(err instanceof Error ? err.message : 'Unable to start transfer job.');
    } finally {
      setStartingTransfer(false);
    }
  };

  const handleSelectCandidate = async (trackMatchId: string, candidate: ScoredCandidate) => {
    if (!activeJobId) return;
    const updated = await api.updateTrackMatch(activeJobId, trackMatchId, {
      action: 'SELECT_CANDIDATE',
      destinationTrackId: candidate.destinationTrackId,
      destinationTitle: candidate.title,
      destinationArtist: candidate.artistOrChannel,
      destinationDurationMs: candidate.durationMs,
    });
    setMatches((prev) => prev.map((m) => (m.id === updated.id ? updated : m)));
    await refreshTransferDetails(activeJobId);
  };

  const handleSkipTrack = async (trackMatchId: string) => {
    if (!activeJobId) return;
    const updated = await api.updateTrackMatch(activeJobId, trackMatchId, { action: 'SKIP' });
    setMatches((prev) => prev.map((m) => (m.id === updated.id ? updated : m)));
    await refreshTransferDetails(activeJobId);
  };

  const handleCustomSearch = async (trackMatchId: string, query: string): Promise<ScoredCandidate[]> => {
    if (!activeJobId) return [];
    return api.manualSearch(activeJobId, trackMatchId, query);
  };

  const handleExecuteTransfer = async () => {
    if (!activeJobId) return;
    setExecutingTransfer(true);
    setBannerError(null);
    try {
      const job = await api.executeTransfer(activeJobId);
      setJobStatus((prev) =>
        prev
          ? { ...prev, status: job.status, currentStage: job.currentStage }
          : null
      );
      await refreshTransferDetails(activeJobId);
    } catch (err) {
      setBannerError(err instanceof Error ? err.message : 'Transfer execution failed.');
    } finally {
      setExecutingTransfer(false);
    }
  };

  return (
    <div className="min-h-screen bg-zinc-950 text-zinc-100">
      <div aria-live="polite" className="visually-hidden">
        {liveNotice}
      </div>

      <header className="border-b border-zinc-900 bg-zinc-950/95">
        <div className="mx-auto flex max-w-5xl items-center justify-between px-4 py-4 sm:px-6">
          <div className="flex items-center gap-2.5">
            <div className="flex h-9 w-9 items-center justify-center rounded-lg bg-emerald-500/15 text-emerald-400">
              <Music2 className="h-5 w-5" aria-hidden="true" />
            </div>
            <div>
              <h1 className="text-base font-bold tracking-tight text-white">Plamig</h1>
              <p className="text-xs text-zinc-400">Cross-Platform Playlist Transfer</p>
            </div>
          </div>

          {authStatus?.authenticated && (
            <span className="text-xs text-zinc-400">
              Session: <span className="font-medium text-zinc-200">{authStatus.username}</span>
            </span>
          )}
        </div>
      </header>

      <main className="mx-auto max-w-5xl space-y-6 px-4 py-6 sm:px-6">
        <ConnectionBar
          connectedAccounts={connectedAccounts}
          onConnect={handleConnect}
          onDisconnect={handleDisconnect}
          busyPlatform={busyPlatform}
        />

        {bannerError && (
          <div
            role="alert"
            className="rounded-xl border border-rose-500/40 bg-rose-500/10 px-4 py-3 text-sm text-rose-200"
          >
            {bannerError}
          </div>
        )}

        <section
          aria-labelledby="transfer-form-heading"
          className="rounded-xl border border-zinc-800 bg-zinc-900/70 p-5"
        >
          <h2 id="transfer-form-heading" className="text-base font-semibold text-zinc-100">
            Transfer Playlist
          </h2>

          <form onSubmit={handlePreviewSubmit} noValidate className="mt-4 space-y-4">
            <div className="grid gap-4 sm:grid-cols-[1fr_auto_1fr] sm:items-end">
              <div>
                <label htmlFor="source-platform" className="mb-1.5 block text-xs font-medium text-zinc-300">
                  Source platform
                </label>
                <select
                  id="source-platform"
                  value={sourcePlatform}
                  onChange={(e) => setSourcePlatform(e.target.value as PlatformType)}
                  className="w-full rounded-lg border border-zinc-700 bg-zinc-950 px-3 py-2.5 text-sm text-zinc-100 focus:border-emerald-500 focus:outline-none"
                >
                  <option value="SPOTIFY">Spotify</option>
                  <option value="APPLE_MUSIC" disabled>
                    Apple Music (Coming soon)
                  </option>
                  <option value="DEEZER" disabled>
                    Deezer (Coming soon)
                  </option>
                </select>
              </div>

              <div className="hidden pb-2.5 text-zinc-500 sm:block" aria-hidden="true">
                <ArrowRightLeft className="h-4 w-4" />
              </div>

              <div>
                <label htmlFor="destination-platform" className="mb-1.5 block text-xs font-medium text-zinc-300">
                  Destination platform
                </label>
                <select
                  id="destination-platform"
                  value={destinationPlatform}
                  onChange={(e) => setDestinationPlatform(e.target.value as PlatformType)}
                  className="w-full rounded-lg border border-zinc-700 bg-zinc-950 px-3 py-2.5 text-sm text-zinc-100 focus:border-emerald-500 focus:outline-none"
                >
                  <option value="YOUTUBE_MUSIC">YouTube Music</option>
                  <option value="TIDAL" disabled>
                    Tidal (Coming soon)
                  </option>
                  <option value="AMAZON_MUSIC" disabled>
                    Amazon Music (Coming soon)
                  </option>
                </select>
              </div>
            </div>

            <div>
              <label htmlFor="playlist-url" className="block text-xs font-medium text-zinc-300">
                Spotify Playlist URL <span aria-hidden="true" className="text-rose-400">*</span>
              </label>
              <span id="playlist-url-hint" className="mt-0.5 block text-xs text-zinc-400">
                Paste an owned or collaborative playlist URL (e.g. https://open.spotify.com/playlist/...)
              </span>
              <div className="mt-1.5 flex flex-col gap-2 sm:flex-row">
                <input
                  ref={playlistInputRef}
                  id="playlist-url"
                  name="playlistUrl"
                  type="url"
                  required
                  value={playlistUrl}
                  autoCorrect="off"
                  autoCapitalize="none"
                  spellCheck={false}
                  aria-invalid={urlTouched && Boolean(urlError) ? 'true' : 'false'}
                  aria-describedby={
                    urlTouched && urlError ? 'playlist-url-hint playlist-url-error' : 'playlist-url-hint'
                  }
                  onChange={(e) => {
                    const next = e.target.value;
                    setPlaylistUrl(next);
                    if (urlError) {
                      setUrlError(validateSpotifyPlaylistInput(next));
                    }
                  }}
                  onBlur={() => {
                    if (playlistUrl.trim().length > 0) {
                      setUrlTouched(true);
                      setUrlError(validateSpotifyPlaylistInput(playlistUrl));
                    }
                  }}
                  placeholder="https://open.spotify.com/playlist/3cEYpjA9oz9GiPac4AsH4n"
                  className="flex-1 rounded-lg border border-zinc-700 bg-zinc-950 px-3.5 py-2.5 text-sm text-zinc-100 placeholder:text-zinc-500 focus:border-emerald-500 focus:outline-none aria-[invalid=true]:border-rose-500"
                />
                <button
                  type="submit"
                  disabled={previewLoading}
                  className="rounded-lg bg-zinc-100 px-4 py-2.5 text-sm font-semibold text-zinc-950 transition hover:bg-white focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-emerald-400 disabled:opacity-50"
                >
                  {previewLoading ? 'Loading...' : 'Preview Playlist'}
                </button>
              </div>
              {urlTouched && urlError && (
                <p id="playlist-url-error" className="mt-1.5 text-xs text-rose-400">
                  {urlError}
                </p>
              )}
            </div>
          </form>

          <p className="mt-4 flex items-start gap-2 text-xs text-zinc-400">
            <Info className="mt-0.5 h-3.5 w-3.5 shrink-0 text-zinc-500" aria-hidden="true" />
            <span>
              Under Spotify Development Mode, only playlists you own or collaborate on can be extracted.
              YouTube Music playlists are created via the official YouTube Data API v3 and prioritized for studio Art Tracks.
            </span>
          </p>
        </section>

        {preview && (
          <PlaylistPreviewCard
            preview={preview}
            destinationPublic={destinationPublic}
            onDestinationPublicChange={setDestinationPublic}
            onStartTransfer={() => void handleStartTransfer()}
            isStarting={startingTransfer}
            canTransfer={youtubeConnected}
          />
        )}

        {jobStatus && <TransferProgressCard status={jobStatus} />}

        {jobStatus &&
          (jobStatus.status === 'AWAITING_REVIEW' || jobStatus.status === 'PAUSED_QUOTA_EXCEEDED') &&
          matches.length > 0 && (
            <MatchReviewPanel
              matches={matches}
              canExecute={youtubeConnected}
              isExecuting={executingTransfer}
              onExecuteTransfer={() => void handleExecuteTransfer()}
              onSelectCandidate={handleSelectCandidate}
              onSkipTrack={handleSkipTrack}
              onCustomSearch={handleCustomSearch}
            />
          )}

        {results && (
          <TransferResultsCard
            results={results}
            onRetry={() => void handleExecuteTransfer()}
            isRetrying={executingTransfer}
          />
        )}
      </main>
    </div>
  );
}

export default App;
