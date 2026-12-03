# Deployment Guide — Plamig

## 1. PostgreSQL Database Setup

1. Create a dedicated PostgreSQL 17 database and least-privilege user:
   ```sql
   CREATE USER plamig_app WITH PASSWORD 'strong-random-password';
   CREATE DATABASE plamig OWNER plamig_app;
   ```
2. Flyway (`src/main/resources/db/migration/V1__init.sql`) automatically creates and validates all tables (`app_users`, `connected_accounts`, `oauth_states`, `tracks`, `transfer_jobs`, `track_matches`, `transfer_results`, `destination_search_cache`) on backend startup.
3. Never use `ddl-auto: update` or `create` in production; keep `spring.jpa.hibernate.ddl-auto=validate`.

---

## 2. Production OAuth Configuration

### Spotify Developer Dashboard
1. Register Redirect URI (must match `SPOTIFY_REDIRECT_URI`, HTTPS in production):
   `https://api.your-domain.com/api/auth/spotify/callback`
2. **Development Mode Constraints (Feb/Mar 2026+):**
   - App owner account must maintain an active **Spotify Premium** subscription.
   - Add up to **5 users** in *Dashboard → App Settings → Users Management*.
   - Only playlists owned/collaborated on by the authenticated user can be read.
3. For public multi-user production beyond 5 users, apply for **Extended Quota Mode** (requires registered organization + ≥ 250k MAUs).

### Google Cloud Console (YouTube Data API v3)
1. Enable **YouTube Data API v3** in your Google Cloud project.
2. Create **Web application** OAuth 2.0 credentials and add authorized redirect URI:
   `https://api.your-domain.com/api/auth/google/callback`
3. **OAuth Consent Screen & Verification:**
   - Scope used: `https://www.googleapis.com/auth/youtube` (plus `openid email profile`).
   - While in **Testing** mode: max 100 test users and **refresh tokens expire every 7 days**.
   - To move to **In Production**: submit for **Google OAuth Sensitive Scope Verification** (privacy policy URL, verified domain, scope justification, and demo video).
4. **YouTube Quota Extension:**
   - Default quotas are **100 `search.list` calls/day** and **10,000 general units/day**.
   - Once deployed and policy-compliant, submit the *YouTube API Services – Audit and Quota Extension Form* for production scale.
   - Keep `app.youtube.cache-ttl-days` ≤ 29 to honor YouTube Developer Policy Section III.E.4 (< 30 days).

---

## 3. Spring Boot Backend Deployment

1. Build the executable JAR:
   ```bash
   cd backend
   ./mvnw clean package
   ```
2. Required production environment variables:
   - `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`
   - `APP_TOKEN_ENCRYPTION_KEY` (32-byte Base64 AES-256 key generated via `openssl rand -base64 32`)
   - `SPOTIFY_CLIENT_ID`, `SPOTIFY_CLIENT_SECRET`, `SPOTIFY_REDIRECT_URI`
   - `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`, `GOOGLE_REDIRECT_URI`
   - `FRONTEND_URL` and `CORS_ALLOWED_ORIGINS` (HTTPS origin of React app)
3. Enable secure session cookies behind HTTPS/reverse proxy:
   - `SERVER_SERVLET_SESSION_COOKIE_SECURE=true`
   - `SERVER_FORWARD_HEADERS_STRATEGY=framework` (when behind Nginx/ALB/Cloudflare)
4. Run:
   ```bash
   java -jar target/plamig-backend-0.0.1-SNAPSHOT.jar
   ```
5. Monitor `/actuator/health` and ensure logs stay at `INFO` (never log `Authorization` headers or decrypted tokens).

---

## 4. React Frontend Deployment

1. Build static production assets:
   ```bash
   cd frontend
   VITE_API_BASE_URL=https://api.your-domain.com npm run build
   ```
2. Serve `frontend/dist/` from Nginx, Cloudflare Pages, Netlify, or S3+CloudFront.
3. **Cookie/Same-Site Topology Tip:** Hosting both frontend (`https://app.your-domain.com`) and backend (`https://api.your-domain.com`) on the same root domain—or reverse-proxying `/api/*` from the frontend Nginx host to Spring Boot—keeps `HttpOnly` session cookies and `XSRF-TOKEN` working cleanly under `SameSite=Lax`.
