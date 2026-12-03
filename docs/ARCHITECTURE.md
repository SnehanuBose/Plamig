# System Architecture — Plamig (Cross-Platform Playlist Transfer Service)

## 1. High-Level Architecture

Plamig is structured as a modular **Java 25 + Spring Boot 4.2.0** backend backed by **PostgreSQL** (with Flyway schema migrations) and a **React 19 + TypeScript + Vite + Tailwind CSS v4** frontend.

```
+-----------------------+       REST / JSON (Session Cookie)       +----------------------------------------+
|  React + TS Frontend  | <--------------------------------------> |       Spring Boot Modular Backend      |
|  (Vite + Tailwind v4) |                                          |                                        |
+-----------------------+                                          |  auth/       -> OAuth2 login/callback  |
                                                                   |  security/   -> AES-GCM + RateLimit    |
                                                                   |  playlist/   -> URL parse & preview    |
                                                                   |  matching/   -> Weighted + version ML  |
                                                                   |  transfer/   -> Idempotent orchestrator|
                                                                   |  integration/                          |
                                                                   |    common/   -> MusicPlatformAdapter   |
                                                                   |    spotify/  -> Spotify Web API (2026) |
                                                                   |    youtube/  -> YouTube Data API v3    |
                                                                   +-------------------+--------------------+
                                                                                       |
                                                                           PostgreSQL 17 + Flyway
```

## 2. Folder Structure

- `backend/src/main/java/com/musictransfer/`
  - `config/` — Typed `@ConfigurationProperties`, CORS, `RestClient` timeouts, async executor
  - `security/` — `SecurityConfig`, `AppUserPrincipal`, `CurrentUserService`, `TokenEncryptionService` (AES-256-GCM), `RateLimitingFilter`
  - `user/` — `AppUserEntity`, `AppUserRepository`, `ConnectedAccountEntity`, `ConnectedAccountRepository`
  - `auth/` — `OAuthStateEntity`, `OAuthStateRepository`, `OAuthService`, `AuthController`
  - `integration/common/` — `PlatformType`, `MusicPlatformAdapter`, `PlatformAdapterRegistry`, normalized domain models, `TokenAwarePlatformClient`
  - `integration/spotify/` — `SpotifyPlatformAdapter` (Feb/Mar 2026 `/playlists/{id}/items` + `limit=50` + `.item`/`.track` support)
  - `integration/youtube/` — `YouTubeMusicPlatformAdapter` (`search.list` + batched `videos.list` Art Track detection + `playlists.insert` + sequential `playlistItems.insert` + verification)
  - `track/` — `TrackEntity`, `TrackRepository`, `DestinationSearchCacheEntity`, `DestinationSearchCacheRepository` (< 30-day TTL)
  - `playlist/` — `PlaylistPreviewService`, `PlaylistController`
  - `matching/` — `VersionType`, `TrackMetadataNormalizer`, `SimilarityCalculator`, `SongMatchingEngine`, `TrackMatchEntity`, `TrackMatchRepository`
  - `transfer/` — `TransferJobEntity`, `TransferResultEntity`, `TransferOrchestratorService`, `TransferController`
  - `exception/` — Domain exceptions & `GlobalExceptionHandler`
  - `common/` — `RetryExecutor` and shared DTO/validation helpers
- `frontend/src/`
  - `api/` — Typed fetch client & API contracts
  - `components/` — Dark-theme accessible UI components (Connection cards, Playlist form & preview, Live progress, Manual match dialog, Verified results summary)
  - `types/` — Shared TypeScript interfaces

## 3. REST API Contract

### Authentication
- `GET /api/auth/status` — Current session status and connected Spotify / YouTube channel details (never returns tokens)
- `GET /api/auth/spotify` — Redirects to Spotify OAuth authorization URL with single-use cryptographic `state`
- `GET /api/auth/spotify/callback` — Validates `state`, exchanges code, encrypts tokens at rest, redirects to UI
- `GET /api/auth/google` — Redirects to Google OAuth authorization URL (`youtube` scope, offline access)
- `GET /api/auth/google/callback` — Validates `state`, exchanges code, inspects active YouTube channel, encrypts tokens, redirects to UI
- `POST /api/auth/disconnect/{platform}` — Deletes stored encrypted tokens and connected account data

### Playlists
- `POST /api/playlists/preview` — Validates playlist URL/platform, extracts metadata + paginated tracks, returns preview DTO
- `GET /api/playlists/{id}?platform=SPOTIFY` — Fetches playlist metadata and tracks for an owned/collaborative playlist

### Transfers & Matching
- `POST /api/transfers` — Creates a `TransferJob`, persists normalized tracks & positions, begins async matching
- `GET /api/transfers/{id}` — Full transfer state, progress metrics, and destination link
- `GET /api/transfers/{id}/status` — Lightweight progress snapshot for polling
- `GET /api/transfers/{id}/matches` — Paginated/filterable track match list with confidence scores & top candidates
- `PATCH /api/transfers/{id}/matches/{trackMatchId}` — Select a suggested candidate, choose custom search videoId, or skip track
- `POST /api/transfers/{id}/matches/{trackMatchId}/search` — Run a custom destination search query for manual selection
- `POST /api/transfers/{id}/execute` — Execute/resume transfer to destination platform + verify destination playlist
- `GET /api/transfers/{id}/results` — Final verified per-track transfer results & summary
- `GET /api/transfers/{id}/export` — Download portable JSON/CSV fallback of extracted tracks & matches
