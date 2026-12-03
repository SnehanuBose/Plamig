import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import App from './App';
import { api } from './api/client';
import { MatchReviewPanel } from './components/MatchReviewPanel';

vi.mock('./api/client', async () => {
  const actual = await vi.importActual<typeof import('./api/client')>('./api/client');
  return {
    ...actual,
    api: {
      ...actual.api,
      getAuthStatus: vi.fn(),
      previewPlaylist: vi.fn(),
      startTransfer: vi.fn(),
      getTransferStatus: vi.fn(),
      getTransferMatches: vi.fn(),
      updateTrackMatch: vi.fn(),
      executeTransfer: vi.fn(),
      getTransferResults: vi.fn(),
    },
  };
});

describe('Plamig App UI', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('renders connection buttons and validates invalid playlist URL on submit', async () => {
    vi.mocked(api.getAuthStatus).mockResolvedValue({
      authenticated: false,
      userId: null,
      username: null,
      email: null,
      connectedAccounts: [],
    });

    render(<App />);

    expect(await screen.findByRole('button', { name: /Connect Spotify/i })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Connect Google/i })).toBeInTheDocument();

    const input = screen.getByLabelText(/Spotify Playlist URL/i);
    fireEvent.change(input, { target: { value: 'not-a-valid-url' } });
    fireEvent.click(screen.getByRole('button', { name: /Preview Playlist/i }));

    await waitFor(() => {
      expect(input).toHaveAttribute('aria-invalid', 'true');
      expect(document.getElementById('playlist-url-error')).toHaveTextContent(
        /Expected a Spotify playlist URL/i
      );
    });
    expect(api.previewPlaylist).not.toHaveBeenCalled();
  });

  it('previews playlist, runs match review, and displays verified destination link', async () => {
    vi.mocked(api.getAuthStatus).mockResolvedValue({
      authenticated: true,
      userId: 'user-1',
      username: 'Alex',
      email: 'alex@example.com',
      connectedAccounts: [
        {
          platform: 'SPOTIFY',
          platformUserId: 'sp-alex',
          displayName: 'Alex',
          channelId: null,
          channelTitle: null,
          expiresAt: '2026-12-30T00:00:00Z',
          tokenExpired: false,
        },
        {
          platform: 'YOUTUBE_MUSIC',
          platformUserId: 'gg-alex',
          displayName: 'Alex',
          channelId: 'UC123',
          channelTitle: 'Alex Music',
          expiresAt: '2026-12-30T00:00:00Z',
          tokenExpired: false,
        },
      ],
    });

    vi.mocked(api.previewPlaylist).mockResolvedValue({
      sourcePlatform: 'SPOTIFY',
      playlistId: '3cEYpjA9oz9GiPac4AsH4n',
      name: 'My Favourite Songs',
      description: null,
      imageUrl: null,
      ownerDisplayName: 'Alex',
      totalTracks: 1,
      playableTracks: 1,
      unavailableTracks: 0,
      externalUrl: 'https://open.spotify.com/playlist/3cEYpjA9oz9GiPac4AsH4n',
      tracks: [
        {
          positionIndex: 0,
          sourceTrackId: 't1',
          title: 'Sunset',
          primaryArtist: 'The Midnight',
          additionalArtists: [],
          albumName: 'Endless Summer',
          durationMs: 274000,
          explicit: false,
          playable: true,
          unavailableReason: null,
        },
      ],
    });

    vi.mocked(api.startTransfer).mockResolvedValue({
      id: 'job-1',
      sourcePlatform: 'SPOTIFY',
      destinationPlatform: 'YOUTUBE_MUSIC',
      sourcePlaylistId: '3cEYpjA9oz9GiPac4AsH4n',
      sourcePlaylistName: 'My Favourite Songs',
      sourcePlaylistImageUrl: null,
      destinationPlaylistId: null,
      destinationPlaylistUrl: null,
      destinationPublic: false,
      status: 'AWAITING_REVIEW',
      currentStage: 'READY_FOR_CONFIRMATION',
      currentTrackName: null,
      processedTracks: 1,
      totalTracks: 1,
      highConfidenceCount: 1,
      manualRequiredCount: 0,
      unmatchedCount: 0,
      successfulTracks: 0,
      failedTracks: 0,
      skippedTracks: 0,
      errorMessage: null,
      createdAt: '2026-12-04T00:00:00Z',
      completedAt: null,
    });

    vi.mocked(api.getTransferStatus).mockResolvedValueOnce({
      id: 'job-1',
      status: 'AWAITING_REVIEW',
      currentStage: 'READY_FOR_CONFIRMATION',
      currentTrackName: null,
      processedTracks: 1,
      totalTracks: 1,
      highConfidenceCount: 1,
      manualRequiredCount: 0,
      unmatchedCount: 0,
      successfulTracks: 0,
      failedTracks: 0,
      skippedTracks: 0,
      destinationPlaylistId: null,
      destinationPlaylistUrl: null,
      errorMessage: null,
    });

    vi.mocked(api.getTransferMatches).mockResolvedValue([
      {
        id: 'm1',
        positionIndex: 0,
        sourceTrackId: 't1',
        title: 'Sunset',
        primaryArtist: 'The Midnight',
        additionalArtists: null,
        albumName: 'Endless Summer',
        durationMs: 274000,
        explicit: false,
        playableSource: true,
        sourceUnavailableReason: null,
        matchStatus: 'AUTO_MATCHED',
        confidenceScore: 0.96,
        selectedDestinationTrackId: 'yt-1',
        selectedDestinationTitle: 'Sunset',
        selectedDestinationArtist: 'The Midnight',
        selectedDestinationAlbum: 'Endless Summer',
        selectedDestinationDurationMs: 274000,
        selectedChannelTitle: 'The Midnight - Topic',
        selectedArtTrack: true,
        candidates: [],
      },
    ]);

    vi.mocked(api.executeTransfer).mockResolvedValue({
      id: 'job-1',
      sourcePlatform: 'SPOTIFY',
      destinationPlatform: 'YOUTUBE_MUSIC',
      sourcePlaylistId: '3cEYpjA9oz9GiPac4AsH4n',
      sourcePlaylistName: 'My Favourite Songs',
      sourcePlaylistImageUrl: null,
      destinationPlaylistId: 'PL_YTM_1',
      destinationPlaylistUrl: 'https://music.youtube.com/playlist?list=PL_YTM_1',
      destinationPublic: false,
      status: 'COMPLETED',
      currentStage: 'VERIFIED_COMPLETED',
      currentTrackName: null,
      processedTracks: 1,
      totalTracks: 1,
      highConfidenceCount: 1,
      manualRequiredCount: 0,
      unmatchedCount: 0,
      successfulTracks: 1,
      failedTracks: 0,
      skippedTracks: 0,
      errorMessage: null,
      createdAt: '2026-12-04T00:00:00Z',
      completedAt: '2026-12-04T00:01:00Z',
    });

    vi.mocked(api.getTransferStatus).mockResolvedValueOnce({
      id: 'job-1',
      status: 'COMPLETED',
      currentStage: 'VERIFIED_COMPLETED',
      currentTrackName: null,
      processedTracks: 1,
      totalTracks: 1,
      highConfidenceCount: 1,
      manualRequiredCount: 0,
      unmatchedCount: 0,
      successfulTracks: 1,
      failedTracks: 0,
      skippedTracks: 0,
      destinationPlaylistId: 'PL_YTM_1',
      destinationPlaylistUrl: 'https://music.youtube.com/playlist?list=PL_YTM_1',
      errorMessage: null,
    });

    vi.mocked(api.getTransferResults).mockResolvedValue({
      transferJobId: 'job-1',
      status: 'COMPLETED',
      sourcePlaylistName: 'My Favourite Songs',
      destinationPlaylistId: 'PL_YTM_1',
      destinationPlaylistUrl: 'https://music.youtube.com/playlist?list=PL_YTM_1',
      totalTracks: 1,
      successfulTracks: 1,
      unmatchedTracks: 0,
      skippedTracks: 0,
      failedTracks: 0,
      items: [
        {
          id: 'res-1',
          positionIndex: 0,
          sourceTrackId: 't1',
          sourceTitle: 'Sunset',
          sourceArtist: 'The Midnight',
          destinationTrackId: 'yt-1',
          destinationTitle: 'Sunset',
          destinationUrl: 'https://music.youtube.com/watch?v=yt-1',
          status: 'TRANSFERRED',
          attemptCount: 1,
          verified: true,
          errorMessage: null,
        },
      ],
    });

    render(<App />);

    expect(await screen.findByText(/Channel: Alex Music/i)).toBeInTheDocument();

    const input = screen.getByLabelText(/Spotify Playlist URL/i);
    fireEvent.change(input, {
      target: { value: 'https://open.spotify.com/playlist/3cEYpjA9oz9GiPac4AsH4n' },
    });
    fireEvent.click(screen.getByRole('button', { name: /Preview Playlist/i }));

    expect(await screen.findByText('My Favourite Songs')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: /Transfer Playlist/i }));

    expect(await screen.findByRole('button', { name: /Create Playlist & Transfer/i })).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: /Create Playlist & Transfer/i }));

    await waitFor(() => {
      const link = screen.getByRole('link', { name: /Open in YouTube Music/i });
      expect(link).toHaveAttribute('href', 'https://music.youtube.com/playlist?list=PL_YTM_1');
    });
  });

  it('opens native manual correction dialog and updates selected candidate', async () => {
    const onSelectCandidate = vi.fn().mockResolvedValue(undefined);
    const onSkipTrack = vi.fn().mockResolvedValue(undefined);
    const onCustomSearch = vi.fn().mockResolvedValue([]);

    render(
      <MatchReviewPanel
        canExecute={true}
        isExecuting={false}
        onExecuteTransfer={vi.fn()}
        onSelectCandidate={onSelectCandidate}
        onSkipTrack={onSkipTrack}
        onCustomSearch={onCustomSearch}
        matches={[
          {
            id: 'match-ambiguous',
            positionIndex: 0,
            sourceTrackId: 'sp-1',
            title: 'Hotel California',
            primaryArtist: 'Eagles',
            additionalArtists: null,
            albumName: 'Hotel California',
            durationMs: 391000,
            explicit: false,
            playableSource: true,
            sourceUnavailableReason: null,
            matchStatus: 'MANUAL_REVIEW_REQUIRED',
            confidenceScore: 0.72,
            selectedDestinationTrackId: null,
            selectedDestinationTitle: null,
            selectedDestinationArtist: null,
            selectedDestinationAlbum: null,
            selectedDestinationDurationMs: null,
            selectedChannelTitle: null,
            selectedArtTrack: false,
            candidates: [
              {
                destinationTrackId: 'yt-studio',
                title: 'Hotel California',
                artistOrChannel: 'Eagles',
                albumHint: 'Hotel California',
                durationMs: 391000,
                artTrack: true,
                detectedVersion: 'STUDIO',
                confidenceScore: 0.94,
                confidenceCategory: 'HIGH',
                matchReason: 'studio',
                externalUrl: 'https://music.youtube.com/watch?v=yt-studio',
                warnings: [],
              },
            ],
          },
        ]}
      />
    );

    fireEvent.click(screen.getByRole('button', { name: /Choose/i }));
    expect(await screen.findByText(/Select Destination Match/i)).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: /Use Match/i }));
    await waitFor(() => {
      expect(onSelectCandidate).toHaveBeenCalledWith(
        'match-ambiguous',
        expect.objectContaining({ destinationTrackId: 'yt-studio' })
      );
    });
  });
});
