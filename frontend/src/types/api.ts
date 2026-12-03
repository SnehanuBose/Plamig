export type PlatformType =
  | 'SPOTIFY'
  | 'YOUTUBE_MUSIC'
  | 'APPLE_MUSIC'
  | 'DEEZER'
  | 'TIDAL'
  | 'AMAZON_MUSIC';

export interface ConnectedPlatform {
  platform: PlatformType;
  platformUserId: string;
  displayName: string | null;
  channelId: string | null;
  channelTitle: string | null;
  expiresAt: string;
  tokenExpired: boolean;
}

export interface AuthStatusResponse {
  authenticated: boolean;
  userId: string | null;
  username: string | null;
  email: string | null;
  connectedAccounts: ConnectedPlatform[];
}

export interface PlaylistTrackPreview {
  positionIndex: number;
  sourceTrackId: string;
  title: string;
  primaryArtist: string;
  additionalArtists: string[];
  albumName: string | null;
  durationMs: number;
  explicit: boolean | null;
  playable: boolean;
  unavailableReason: string | null;
}

export interface PlaylistPreviewResponse {
  sourcePlatform: PlatformType;
  playlistId: string;
  name: string;
  description: string | null;
  imageUrl: string | null;
  ownerDisplayName: string | null;
  totalTracks: number;
  playableTracks: number;
  unavailableTracks: number;
  externalUrl: string | null;
  tracks: PlaylistTrackPreview[];
}

export type TransferStatus =
  | 'CREATED'
  | 'EXTRACTING'
  | 'MATCHING'
  | 'AWAITING_REVIEW'
  | 'TRANSFERRING'
  | 'VERIFYING'
  | 'COMPLETED'
  | 'COMPLETED_WITH_PARTIAL_FAILURES'
  | 'PAUSED_QUOTA_EXCEEDED'
  | 'FAILED';

export type MatchStatus =
  | 'AUTO_MATCHED'
  | 'MANUAL_REVIEW_REQUIRED'
  | 'MANUALLY_SELECTED'
  | 'UNMATCHED'
  | 'SKIPPED'
  | 'UNAVAILABLE_SOURCE';

export type ConfidenceCategory = 'HIGH' | 'MEDIUM' | 'LOW';

export interface ScoredCandidate {
  destinationTrackId: string;
  title: string;
  artistOrChannel: string;
  albumHint: string | null;
  durationMs: number;
  artTrack: boolean;
  detectedVersion: string;
  confidenceScore: number;
  confidenceCategory: ConfidenceCategory;
  matchReason: string;
  externalUrl: string | null;
  warnings: string[];
}

export interface TransferJob {
  id: string;
  sourcePlatform: PlatformType;
  destinationPlatform: PlatformType;
  sourcePlaylistId: string;
  sourcePlaylistName: string;
  sourcePlaylistImageUrl: string | null;
  destinationPlaylistId: string | null;
  destinationPlaylistUrl: string | null;
  destinationPublic: boolean;
  status: TransferStatus;
  currentStage: string;
  currentTrackName: string | null;
  processedTracks: number;
  totalTracks: number;
  highConfidenceCount: number;
  manualRequiredCount: number;
  unmatchedCount: number;
  successfulTracks: number;
  failedTracks: number;
  skippedTracks: number;
  errorMessage: string | null;
  createdAt: string;
  completedAt: string | null;
}

export interface TransferStatusSnapshot {
  id: string;
  status: TransferStatus;
  currentStage: string;
  currentTrackName: string | null;
  processedTracks: number;
  totalTracks: number;
  highConfidenceCount: number;
  manualRequiredCount: number;
  unmatchedCount: number;
  successfulTracks: number;
  failedTracks: number;
  skippedTracks: number;
  destinationPlaylistId: string | null;
  destinationPlaylistUrl: string | null;
  errorMessage: string | null;
}

export interface TrackMatch {
  id: string;
  positionIndex: number;
  sourceTrackId: string;
  title: string;
  primaryArtist: string;
  additionalArtists: string | null;
  albumName: string | null;
  durationMs: number;
  explicit: boolean | null;
  playableSource: boolean;
  sourceUnavailableReason: string | null;
  matchStatus: MatchStatus;
  confidenceScore: number;
  selectedDestinationTrackId: string | null;
  selectedDestinationTitle: string | null;
  selectedDestinationArtist: string | null;
  selectedDestinationAlbum: string | null;
  selectedDestinationDurationMs: number | null;
  selectedChannelTitle: string | null;
  selectedArtTrack: boolean;
  candidates: ScoredCandidate[];
}

export type TransferItemStatus =
  | 'PENDING'
  | 'TRANSFERRED'
  | 'FAILED'
  | 'SKIPPED'
  | 'UNMATCHED';

export interface TransferResultItem {
  id: string;
  positionIndex: number;
  sourceTrackId: string;
  sourceTitle: string;
  sourceArtist: string;
  destinationTrackId: string | null;
  destinationTitle: string | null;
  destinationUrl: string | null;
  status: TransferItemStatus;
  attemptCount: number;
  verified: boolean;
  errorMessage: string | null;
}

export interface TransferResultsResponse {
  transferJobId: string;
  status: TransferStatus;
  sourcePlaylistName: string;
  destinationPlaylistId: string | null;
  destinationPlaylistUrl: string | null;
  totalTracks: number;
  successfulTracks: number;
  unmatchedTracks: number;
  skippedTracks: number;
  failedTracks: number;
  items: TransferResultItem[];
}

export interface ApiErrorPayload {
  timestamp: string;
  status: number;
  error: string;
  code: string;
  message: string;
  path: string;
  fieldErrors?: Record<string, string>;
}
