import type {
  ApiErrorPayload,
  AuthStatusResponse,
  PlatformType,
  PlaylistPreviewResponse,
  ScoredCandidate,
  TrackMatch,
  TransferJob,
  TransferResultsResponse,
  TransferStatusSnapshot,
} from '../types/api';

export class ApiClientError extends Error {
  readonly status: number;
  readonly code: string;

  constructor(status: number, code: string, message: string) {
    super(message);
    this.status = status;
    this.code = code;
  }
}

const API_BASE = import.meta.env.VITE_API_BASE_URL ?? '';

function getCookie(name: string): string | null {
  if (typeof document === 'undefined') return null;
  const escaped = name.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
  const match = document.cookie.match(new RegExp(`(?:^|; )${escaped}=([^;]*)`));
  return match ? decodeURIComponent(match[1]) : null;
}

async function request<T>(path: string, init: RequestInit = {}): Promise<T> {
  const method = (init.method ?? 'GET').toUpperCase();
  const headers = new Headers(init.headers);

  if (init.body && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json');
  }
  if (!['GET', 'HEAD', 'OPTIONS'].includes(method)) {
    const xsrf = getCookie('XSRF-TOKEN');
    if (xsrf) {
      headers.set('X-XSRF-TOKEN', xsrf);
    }
  }

  const response = await fetch(`${API_BASE}${path}`, {
    ...init,
    headers,
    credentials: 'include',
  });

  if (response.status === 204) {
    return undefined as T;
  }

  if (!response.ok) {
    let payload: Partial<ApiErrorPayload> = {};
    try {
      payload = (await response.json()) as Partial<ApiErrorPayload>;
    } catch {
      // Fallback to HTTP status message when error body is not JSON.
    }
    throw new ApiClientError(
      response.status,
      payload.code ?? 'HTTP_ERROR',
      payload.message ?? `Request failed with HTTP ${response.status}`
    );
  }

  return (await response.json()) as T;
}

export const api = {
  getAuthStatus(): Promise<AuthStatusResponse> {
    return request<AuthStatusResponse>('/api/auth/status');
  },

  getOAuthConnectUrl(platform: 'spotify' | 'google'): string {
    return `${API_BASE}/api/auth/${platform}`;
  },

  disconnectPlatform(platform: PlatformType): Promise<void> {
    return request<void>(`/api/auth/disconnect/${platform}`, { method: 'POST' });
  },

  previewPlaylist(sourcePlatform: PlatformType, playlistUrl: string): Promise<PlaylistPreviewResponse> {
    return request<PlaylistPreviewResponse>('/api/playlists/preview', {
      method: 'POST',
      body: JSON.stringify({ sourcePlatform, playlistUrl }),
    });
  },

  startTransfer(payload: {
    sourcePlatform: PlatformType;
    destinationPlatform: PlatformType;
    playlistUrl: string;
    destinationPublic: boolean;
    autoExecuteIfAllHighConfidence: boolean;
  }): Promise<TransferJob> {
    return request<TransferJob>('/api/transfers', {
      method: 'POST',
      body: JSON.stringify(payload),
    });
  },

  listTransfers(): Promise<TransferJob[]> {
    return request<TransferJob[]>('/api/transfers');
  },

  getTransfer(id: string): Promise<TransferJob> {
    return request<TransferJob>(`/api/transfers/${id}`);
  },

  getTransferStatus(id: string): Promise<TransferStatusSnapshot> {
    return request<TransferStatusSnapshot>(`/api/transfers/${id}/status`);
  },

  getTransferMatches(id: string): Promise<TrackMatch[]> {
    return request<TrackMatch[]>(`/api/transfers/${id}/matches`);
  },

  updateTrackMatch(
    jobId: string,
    trackMatchId: string,
    payload: {
      action: 'SELECT_CANDIDATE' | 'SKIP';
      destinationTrackId?: string;
      destinationTitle?: string;
      destinationArtist?: string;
      destinationDurationMs?: number;
    }
  ): Promise<TrackMatch> {
    return request<TrackMatch>(`/api/transfers/${jobId}/matches/${trackMatchId}`, {
      method: 'PATCH',
      body: JSON.stringify(payload),
    });
  },

  manualSearch(jobId: string, trackMatchId: string, query: string): Promise<ScoredCandidate[]> {
    return request<ScoredCandidate[]>(`/api/transfers/${jobId}/matches/${trackMatchId}/search`, {
      method: 'POST',
      body: JSON.stringify({ query }),
    });
  },

  executeTransfer(id: string): Promise<TransferJob> {
    return request<TransferJob>(`/api/transfers/${id}/execute`, {
      method: 'POST',
    });
  },

  getTransferResults(id: string): Promise<TransferResultsResponse> {
    return request<TransferResultsResponse>(`/api/transfers/${id}/results`);
  },

  getExportCsvUrl(id: string): string {
    return `${API_BASE}/api/transfers/${id}/export`;
  },
};
