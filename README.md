# Plamig — Cross-Platform Music Playlist Transfer Service

**Plamig** is a full-stack web application that transfers playlists from **Spotify** to **YouTube Music** with confidence-scored track matching, version guardrails (studio vs. live, remix, acoustic, instrumental, cover, karaoke, and fan uploads), manual match review, zero-search-quota **Odesli** pre-resolution, idempotent retries, and destination playlist verification.

---

## Table of Contents

- [Key Features](#key-features)
- [System Architecture](#system-architecture)
- [Transfer & Matching Workflow](#transfer--matching-workflow)
- [Database Schema](#database-schema)
- [Song Matching Engine & Version Guardrails](#song-matching-engine--version-guardrails)
- [YouTube Quota Optimization (Odesli + Cache)](#youtube-quota-optimization-odesli--cache)
- [Security & Reliability](#security--reliability)
- [Tech Stack](#tech-stack)
- [Project Structure](#project-structure)
- [REST API Reference](#rest-api-reference)
- [Local Setup & Running](#local-setup--running)
- [Running Tests](#running-tests)
- [Further Documentation](#further-documentation)

---

## Key Features

- **OAuth 2.0 Authentication:** Connects Spotify and Google/YouTube accounts with single-use cryptographic `state` validation and automatic token refresh.
- **Full Playlist Extraction:** Paginates large Spotify playlists (`limit=50`), preserves exact track positions, extracts primary + featured artists, album metadata, duration, explicit flag, and surfaces unavailable/restricted tracks cleanly.
- **Odesli-First Resolution + YouTube Fallback:** Looks up Spotify track IDs via the free **Odesli (Songlink)** API first (consuming **0** YouTube `search.list` quota) and automatically falls back to YouTube Data API `search.list` when needed.
- **Weighted Song Matching Engine:** Scores candidates across title, artist, duration, and album similarity, boosts YouTube Music Art Tracks, and blocks silent substitutions (e.g., karaoke, fan uploads, or live/remix mismatches).
- **Interactive Manual Review:** Low- and medium-confidence matches can be reviewed, swapped from top candidates, searched with custom queries, or skipped before creating the destination playlist.
- **Idempotent Execution & Verification:** Preserves exact track order, prevents duplicate playlist creation on resume, tracks per-song status, verifies added items on YouTube, and supports JSON/CSV export.

---

## System Architecture

Plamig uses a decoupled **React + TypeScript** frontend communicating over session-authenticated REST APIs with a modular **Spring Boot** backend and **PostgreSQL / Flyway** persistence.

```mermaid
flowchart LR
    UI["React 19 + TypeScript UI<br/>(Vite 8 + Tailwind CSS v4)"]

    subgraph Backend["Spring Boot 4.2.0 Backend (Java 25)"]
        direction TB
        SEC["Security & Filter Layer<br/>(Session Cookies, CSRF, RateLimitingFilter, AES-256-GCM)"]
        CTRL["REST Controllers<br/>(AuthController, PlaylistController, TransferController)"]
        ORCH["TransferOrchestratorService<br/>& SongMatchingEngine"]
        ADAPT["MusicPlatformAdapter Registry<br/>& TokenAwarePlatformClient"]
        REPO["Spring Data JPA Repositories<br/>(Flyway Migrations)"]
        SEC --> CTRL --> ORCH --> ADAPT
        ORCH --> REPO
    end

    subgraph External["External APIs"]
        SP["Spotify Web API<br/>(OAuth, Playlists, Tracks)"]
        OD["Odesli / Songlink API<br/>(Zero-Quota Video ID Lookup)"]
        YT["YouTube Data API v3<br/>(videos.list, search.list, Playlists)"]
    end

    DB[("PostgreSQL 17<br/>(or H2 dev mode)")]

    UI <-->|"REST / JSON (/api proxy)"| SEC
    ADAPT <-->|"HTTPS + OAuth2"| SP
    ADAPT <-->|"HTTPS Lookup"| OD
    ADAPT <-->|"HTTPS + OAuth2"| YT
    REPO <-->|"JDBC / Hibernate"| DB
```

---

## Transfer & Matching Workflow

Every transfer runs through deterministic, resumable stages so partial failures or API limits never silently drop songs or create duplicate destination playlists.

```mermaid
sequenceDiagram
    actor User
    participant UI as Frontend (React)
    participant API as Backend (Spring Boot)
    participant SP as Spotify Web API
    participant OD as Odesli API
    participant YT as YouTube Data API v3
    participant DB as PostgreSQL / H2

    User->>UI: Connect Spotify & Google accounts
    API->>SP: OAuth2 code exchange + profile
    API->>YT: OAuth2 code exchange + channel check
    API->>DB: Store AES-256-GCM encrypted tokens

    User->>UI: Paste Spotify playlist URL
    UI->>API: POST /api/playlists/preview
    API->>SP: Paginated playlist + tracks fetch
    API-->>UI: Playlist metadata & track preview

    User->>UI: Start transfer
    UI->>API: POST /api/transfers
    API->>DB: Create TransferJob & ordered TrackMatch rows

    loop For each playable track
        API->>DB: Check destination_search_cache (29-day TTL)
        alt Cache miss
            API->>OD: Lookup Spotify track ID -> YouTube videoId(s)
            alt Odesli miss or custom override
                API->>YT: search.list (category=10, 100 quota units)
            end
            API->>YT: videos.list (duration, Art Track, region status, 1 unit)
            API->>DB: Cache candidates
        end
        API->>API: SongMatchingEngine scores & classifies (HIGH / MEDIUM / LOW)
    end

    opt Medium or Low confidence tracks exist
        User->>UI: Review uncertain tracks / run custom search
        UI->>API: PATCH /api/transfers/{id}/matches/{matchId}
    end

    User->>UI: Execute transfer
    UI->>API: POST /api/transfers/{id}/execute
    API->>YT: playlists.insert (once per job)
    API->>YT: playlistItems.insert (ordered, position-tracked)
    API->>YT: playlistItems.list (verify destination items)
    API->>DB: Save verified TransferResults & mark COMPLETED
    API-->>UI: Final summary & YouTube Music playlist URL
```

---

## Database Schema

Schema migrations are managed automatically by Flyway ([V1__init.sql](backend/src/main/resources/db/migration/V1__init.sql)).

```mermaid
erDiagram
    app_users ||--o{ connected_accounts : "owns"
    app_users ||--o{ transfer_jobs : "initiates"
    transfer_jobs ||--o{ track_matches : "contains"
    tracks ||--o{ track_matches : "matched_in"
    transfer_jobs ||--o{ transfer_results : "records"
    track_matches ||--|| transfer_results : "produces"
    tracks ||--o{ transfer_results : "transferred_as"

    app_users {
        uuid id PK
        varchar email
        varchar username
        timestamptz created_at
    }
    connected_accounts {
        uuid id PK
        uuid user_id FK
        varchar platform
        varchar platform_user_id
        text encrypted_access_token
        text encrypted_refresh_token
        timestamptz expires_at
    }
    oauth_states {
        varchar state PK
        uuid user_id
        varchar platform
        timestamptz expires_at
    }
    tracks {
        uuid id PK
        varchar source_platform
        varchar source_track_id
        varchar title
        varchar primary_artist
        integer duration_ms
        varchar detected_version
    }
    transfer_jobs {
        uuid id PK
        uuid user_id FK
        varchar source_platform
        varchar destination_platform
        varchar source_playlist_id
        varchar destination_playlist_id
        varchar status
        integer total_tracks
        integer successful_tracks
    }
    track_matches {
        uuid id PK
        uuid transfer_job_id FK
        uuid track_id FK
        integer position_index
        varchar selected_destination_track_id
        double confidence_score
        varchar match_status
    }
    transfer_results {
        uuid id PK
        uuid transfer_job_id FK
        uuid track_match_id FK
        integer position_index
        varchar status
        boolean verified
    }
    destination_search_cache {
        uuid id PK
        varchar destination_platform
        varchar query_key
        text candidates_json
        timestamptz expires_at
    }
```

---

## Song Matching Engine & Version Guardrails

Implemented in [SongMatchingEngine.java](backend/src/main/java/com/musictransfer/matching/SongMatchingEngine.java), candidate evaluation combines normalized text/Levenshtein/token similarity, artist extraction, duration proximity, and strict version guardrails:

### Weighted Base Score

$$\text{Base Score} = 0.38 \cdot S_{\text{title}} + 0.30 \cdot S_{\text{artist}} + 0.22 \cdot S_{\text{duration}} + 0.10 \cdot S_{\text{album}}$$

- **Art Track Bonus:** `+0.06` when the YouTube video is an official auto-generated YouTube Music Art Track (`"Provided to YouTube by..."`).
- **Featured Artists Bonus:** `+0.06` to artist score when featured/additional artists appear in the candidate title or channel.

### Guardrails & Penalties

| Condition | Penalty / Hard Cap |
| :--- | :--- |
| Karaoke or Fan Upload (when not requested) | `-0.55`, capped below medium threshold |
| Region-restricted video | `-0.50`, capped below medium threshold |
| Non-music YouTube category (`categoryId != 10`) | `-0.40`, capped below high threshold |
| Recording version mismatch (e.g., Live/Remix/Acoustic/Cover vs. Studio) | `-0.35`, capped below high threshold |
| Clean/edited candidate when explicit track requested | `-0.14`, capped below high threshold |
| Duration differs by `> 30s` | Capped below high threshold |
| Core title `< 0.45` or artist `< 0.35` | Capped below medium threshold |

### Confidence Thresholds (Configurable in `application.yml`)

| Category | Default Score Range | Behavior |
| :--- | :--- | :--- |
| `HIGH` (`AUTO_MATCHED`) | `>= 0.82` | Automatically selected for transfer |
| `MEDIUM` (`MANUAL_REVIEW_REQUIRED`) | `0.55 – 0.81` | Held for user confirmation |
| `LOW` (`UNMATCHED`) | `< 0.55` | Marked unmatched; user can manually search or skip |

---

## YouTube Quota Optimization (Odesli + Cache)

By default, unverified Google Cloud projects limit YouTube Data API v3 **`search.list`** to **100 queries per day** (at 100 quota units each), while the general daily quota is **10,000 units/day** (`videos.list` costs 1 unit; `playlistItems.insert` costs 50 units).

Plamig minimizes quota usage using a 3-tier lookup path inside [YouTubeMusicPlatformAdapter.java](backend/src/main/java/com/musictransfer/integration/youtube/YouTubeMusicPlatformAdapter.java) and [TransferOrchestratorService.java](backend/src/main/java/com/musictransfer/transfer/TransferOrchestratorService.java):

1. **Database Search Cache (`destination_search_cache`):** Stores candidate results for **29 days** (`app.youtube.cache-ttl-days: 29`). Re-runs and overlapping playlists reuse cached candidates with **0 YouTube API calls**.
2. **Odesli (Songlink) Pre-Resolution ([OdesliClient.java](backend/src/main/java/com/musictransfer/integration/youtube/OdesliClient.java)):** Resolves Spotify track IDs to YouTube / YouTube Music `videoId`s via `https://api.song.link/v1-alpha.1/links` using **0 `search.list` quota**, then calls `videos.list` (1 unit) to verify duration and Art Track metadata.
3. **YouTube `search.list` Fallback:** Invoked only when Odesli returns no match or when the user runs a custom manual search query.

> **Important Note on YouTube Music Playlists:** YouTube does not expose a separate public "YouTube Music-only" REST API. Plamig creates playlists via the official YouTube Data API v3 (`playlists.insert` + `playlistItems.insert`), which appear in both YouTube and YouTube Music when populated with music/Art Track videos (`https://music.youtube.com/playlist?list=...`).

---

## Security & Reliability

- **Token Encryption at Rest:** OAuth access and refresh tokens are encrypted with **AES-256-GCM** (`TokenEncryptionService`) before storage in `connected_accounts` and are never returned to the frontend.
- **OAuth CSRF Protection:** Single-use expiring `state` tokens stored in `oauth_states`.
- **Session & HTTP Security:** `HttpOnly`, `SameSite=Lax` session cookies, Spring Security CSRF protection, strict CORS allowlist, and per-client API rate limiting (`RateLimitingFilter`).
- **Idempotency & Safe Retries:** Exponential backoff retries for transient 429/5xx errors (`RetryExecutor`), automatic token refresh on 401 (`TokenAwarePlatformClient`), and unique constraints on `(transfer_job_id, position_index)` to prevent duplicate items on resume.

---

## Tech Stack

| Layer | Technologies |
| :--- | :--- |
| **Frontend** | React 19, TypeScript 7, Vite 8, Tailwind CSS v4, Lucide Icons, Vitest + Testing Library |
| **Backend** | Java 25 LTS, Spring Boot 4.2.0 (Web MVC, Security, Data JPA, Validation, Actuator), Jackson 3, Lombok |
| **Database** | PostgreSQL 17, Flyway Migrations, H2 (PostgreSQL compatibility mode for `dev` & `test`) |
| **Testing** | JUnit 5, Mockito, Spring MockMvc, `MockRestServiceServer`, Vitest, oxlint |

---

## Project Structure

```text
Plamig/
├── .env.example                          # Environment variable template
├── .gitignore                            # Root Git ignore rules
├── start-plamig.bat                      # Windows one-click launcher (Backend -> Frontend -> Browser)
├── docs/
│   ├── ARCHITECTURE.md                   # Detailed architecture & API overview
│   └── DEPLOYMENT.md                     # Production deployment checklist
├── backend/
│   ├── pom.xml                           # Maven build (Spring Boot 4.2.0, Java 25)
│   └── src/main/
│       ├── java/com/musictransfer/
│       │   ├── auth/                     # OAuth endpoints, state persistence, callback handling
│       │   ├── common/                   # RetryExecutor & shared helpers
│       │   ├── config/                   # AppProperties, RestClient, Async config
│       │   ├── exception/                # Typed exceptions & GlobalExceptionHandler
│       │   ├── integration/
│       │   │   ├── common/               # MusicPlatformAdapter, Registry, TokenAwarePlatformClient
│       │   │   ├── spotify/              # Spotify Web API adapter
│       │   │   └── youtube/              # YouTubeMusicPlatformAdapter & OdesliClient
│       │   ├── matching/                 # SongMatchingEngine, Normalizer, SimilarityCalculator
│       │   ├── playlist/                 # Playlist preview controller & service
│       │   ├── security/                 # SecurityConfig, AES-256-GCM encryption, RateLimitingFilter
│       │   ├── track/                    # TrackEntity & 29-day DestinationSearchCache
│       │   ├── transfer/                 # TransferOrchestratorService, async runner, results
│       │   └── user/                     # AppUser & ConnectedAccount entities
│       └── resources/
│           ├── application.yml           # Main configuration & environment bindings
│           ├── application-dev.yml       # H2 PostgreSQL-mode profile for zero-setup local dev
│           └── db/migration/V1__init.sql # Flyway database schema
└── frontend/
    ├── package.json
    ├── vite.config.ts                    # Dev server & /api proxy to localhost:8080
    └── src/
        ├── api/client.ts                 # Typed REST client
        ├── components/                   # ConnectionBar, PlaylistPreviewCard, MatchReviewPanel, etc.
        ├── types/api.ts                  # TypeScript API models
        └── utils/format.ts
```

---

## REST API Reference

| Area | Method & Path | Description |
| :--- | :--- | :--- |
| **Auth** | `GET /api/auth/status` | Current session & connected platform summary |
| | `GET /api/auth/spotify` | Redirects to Spotify OAuth authorization |
| | `GET /api/auth/spotify/callback` | Validates state, exchanges code, encrypts tokens |
| | `GET /api/auth/google` | Redirects to Google OAuth (`youtube` scope, offline access) |
| | `GET /api/auth/google/callback` | Validates state, exchanges code, verifies YouTube channel |
| | `POST /api/auth/disconnect/{platform}` | Deletes stored credentials for a platform |
| **Playlists** | `POST /api/playlists/preview` | Validates playlist URL & returns paginated track metadata |
| | `GET /api/playlists/{id}?platform=SPOTIFY` | Fetches playlist metadata and tracks |
| **Transfers** | `POST /api/transfers` | Creates a `TransferJob` and starts async track matching |
| | `GET /api/transfers/{id}` | Full transfer job details and destination playlist link |
| | `GET /api/transfers/{id}/status` | Lightweight progress snapshot for UI polling |
| | `GET /api/transfers/{id}/matches` | Paginated/filterable match candidates & confidence scores |
| | `PATCH /api/transfers/{id}/matches/{matchId}` | Select candidate, apply custom videoId, or skip track |
| | `POST /api/transfers/{id}/matches/{matchId}/search` | Custom destination track search for manual selection |
| | `POST /api/transfers/{id}/execute` | Creates playlist, adds tracks in order, verifies items |
| | `GET /api/transfers/{id}/results` | Final per-track verified transfer results |
| | `GET /api/transfers/{id}/export` | Downloads portable JSON/CSV export of track matches |

---

## Local Setup & Running

### Prerequisites

- **Java 25 LTS** (Maven Wrapper `mvnw` / `mvnw.cmd` is included)
- **Node.js 20+** and **npm**
- **PostgreSQL 17** (optional if running with the `dev` H2 profile)
- **Spotify Developer App** and **Google Cloud OAuth App**

### 1. Configure OAuth Apps (`127.0.0.1`)

> **Why `127.0.0.1` instead of `localhost`?** Spotify blocks plain `http://localhost` redirect URIs as insecure and requires `http://127.0.0.1`. Using `127.0.0.1` consistently across OAuth callbacks, `FRONTEND_URL`, and your browser ensures the `JSESSIONID` cookie stays on the same host.

1. **Spotify Developer Dashboard:**
   - Enable **Web API**.
   - Add Redirect URI: `http://127.0.0.1:8080/api/auth/spotify/callback`
2. **Google Cloud Console:**
   - Enable **YouTube Data API v3** under **APIs & Services → Library**.
   - Configure the **OAuth consent screen** (add your Google account as a Test User while in Testing mode).
   - Create an **OAuth Client ID (Web application)** with Authorized Redirect URI: `http://127.0.0.1:8080/api/auth/google/callback`

### 2. Configure Credentials

Copy `.env.example` and supply your values via environment variables (recommended) or `backend/src/main/resources/application-local.yml`:

```powershell
$env:FRONTEND_URL="http://127.0.0.1:5173"
$env:SPOTIFY_CLIENT_ID="your_spotify_client_id"
$env:SPOTIFY_CLIENT_SECRET="your_spotify_client_secret"
$env:SPOTIFY_REDIRECT_URI="http://127.0.0.1:8080/api/auth/spotify/callback"
$env:GOOGLE_CLIENT_ID="your_google_client_id"
$env:GOOGLE_CLIENT_SECRET="your_google_client_secret"
$env:GOOGLE_REDIRECT_URI="http://127.0.0.1:8080/api/auth/google/callback"
```

### 3. Run the Application

#### Option A: One-Click Windows Launcher
Double-click [`start-plamig.bat`](start-plamig.bat) in the repository root. It starts the backend (`dev` profile), waits until port `8080` is ready, launches the Vite frontend on `127.0.0.1:5173`, and opens the app in your browser.

#### Option B: Manual Start (PowerShell)

1. **Backend (H2 `dev` profile):**
   ```powershell
   cd backend
   .\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev"
   ```
   *(Or omit `-Dspring-boot.run.profiles=dev` and configure `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` for PostgreSQL 17.)*

2. **Frontend:**
   ```powershell
   cd frontend
   npm install
   npm run dev -- --host 127.0.0.1
   ```

3. Open **`http://127.0.0.1:5173`** in your browser.

---

## Running Tests

### Backend (30 JUnit 5 + Mockito + MockMvc tests)
```powershell
cd backend
.\mvnw.cmd test
```

### Frontend (Lint, TypeScript/Vite build, Vitest)
```powershell
cd frontend
npm run lint
npm run build
npx vitest run
```

---

## Further Documentation

- [System Architecture Notes](docs/ARCHITECTURE.md)
- [Production Deployment Guide](docs/DEPLOYMENT.md)
