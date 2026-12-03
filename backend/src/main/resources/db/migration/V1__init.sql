CREATE TABLE IF NOT EXISTS app_users (
    id UUID PRIMARY KEY,
    email VARCHAR(255),
    username VARCHAR(120) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_app_users_email ON app_users (email);

CREATE TABLE IF NOT EXISTS connected_accounts (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES app_users (id) ON DELETE CASCADE,
    platform VARCHAR(32) NOT NULL,
    platform_user_id VARCHAR(255) NOT NULL,
    platform_display_name VARCHAR(255),
    channel_id VARCHAR(255),
    channel_title VARCHAR(255),
    encrypted_access_token TEXT NOT NULL,
    encrypted_refresh_token TEXT,
    token_type VARCHAR(32),
    scopes TEXT,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_connected_account_user_platform UNIQUE (user_id, platform)
);

CREATE INDEX IF NOT EXISTS idx_connected_accounts_user ON connected_accounts (user_id);

CREATE TABLE IF NOT EXISTS oauth_states (
    state VARCHAR(128) PRIMARY KEY,
    user_id UUID NOT NULL,
    platform VARCHAR(32) NOT NULL,
    redirect_after VARCHAR(512),
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_oauth_states_expires_at ON oauth_states (expires_at);

CREATE TABLE IF NOT EXISTS tracks (
    id UUID PRIMARY KEY,
    source_platform VARCHAR(32) NOT NULL,
    source_track_id VARCHAR(255) NOT NULL,
    title VARCHAR(500) NOT NULL,
    primary_artist VARCHAR(300) NOT NULL,
    additional_artists TEXT,
    album_name VARCHAR(500),
    duration_ms INTEGER NOT NULL,
    explicit BOOLEAN,
    isrc VARCHAR(32),
    normalized_title VARCHAR(500) NOT NULL,
    normalized_artist VARCHAR(300) NOT NULL,
    detected_version VARCHAR(32) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_tracks_source_platform_track UNIQUE (source_platform, source_track_id)
);

CREATE TABLE IF NOT EXISTS transfer_jobs (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES app_users (id) ON DELETE CASCADE,
    source_platform VARCHAR(32) NOT NULL,
    destination_platform VARCHAR(32) NOT NULL,
    source_playlist_id VARCHAR(255) NOT NULL,
    source_playlist_name VARCHAR(500) NOT NULL,
    source_playlist_image_url VARCHAR(1000),
    destination_playlist_id VARCHAR(255),
    destination_playlist_url VARCHAR(1000),
    destination_public BOOLEAN NOT NULL DEFAULT FALSE,
    status VARCHAR(40) NOT NULL,
    current_stage VARCHAR(64) NOT NULL,
    current_track_name VARCHAR(500),
    processed_tracks INTEGER NOT NULL DEFAULT 0,
    total_tracks INTEGER NOT NULL DEFAULT 0,
    high_confidence_count INTEGER NOT NULL DEFAULT 0,
    manual_required_count INTEGER NOT NULL DEFAULT 0,
    unmatched_count INTEGER NOT NULL DEFAULT 0,
    successful_tracks INTEGER NOT NULL DEFAULT 0,
    failed_tracks INTEGER NOT NULL DEFAULT 0,
    skipped_tracks INTEGER NOT NULL DEFAULT 0,
    error_message TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    completed_at TIMESTAMP WITH TIME ZONE
);

CREATE INDEX IF NOT EXISTS idx_transfer_jobs_user_created ON transfer_jobs (user_id, created_at DESC);

CREATE TABLE IF NOT EXISTS track_matches (
    id UUID PRIMARY KEY,
    transfer_job_id UUID NOT NULL REFERENCES transfer_jobs (id) ON DELETE CASCADE,
    track_id UUID NOT NULL REFERENCES tracks (id),
    position_index INTEGER NOT NULL,
    is_playable_source BOOLEAN NOT NULL DEFAULT TRUE,
    source_unavailable_reason VARCHAR(255),
    selected_destination_track_id VARCHAR(255),
    selected_destination_title VARCHAR(500),
    selected_destination_artist VARCHAR(300),
    selected_destination_album VARCHAR(500),
    selected_destination_duration_ms INTEGER,
    selected_channel_title VARCHAR(255),
    selected_is_art_track BOOLEAN NOT NULL DEFAULT FALSE,
    confidence_score DOUBLE PRECISION NOT NULL DEFAULT 0.0,
    match_status VARCHAR(32) NOT NULL,
    candidates_json TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_track_matches_job_position UNIQUE (transfer_job_id, position_index)
);

CREATE INDEX IF NOT EXISTS idx_track_matches_job_status ON track_matches (transfer_job_id, match_status);

CREATE TABLE IF NOT EXISTS transfer_results (
    id UUID PRIMARY KEY,
    transfer_job_id UUID NOT NULL REFERENCES transfer_jobs (id) ON DELETE CASCADE,
    track_match_id UUID NOT NULL REFERENCES track_matches (id) ON DELETE CASCADE,
    track_id UUID NOT NULL REFERENCES tracks (id),
    position_index INTEGER NOT NULL,
    destination_track_id VARCHAR(255),
    destination_playlist_item_id VARCHAR(255),
    status VARCHAR(32) NOT NULL,
    attempt_count INTEGER NOT NULL DEFAULT 0,
    verified BOOLEAN NOT NULL DEFAULT FALSE,
    error_message TEXT,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_transfer_results_match UNIQUE (track_match_id),
    CONSTRAINT uk_transfer_results_job_position UNIQUE (transfer_job_id, position_index)
);

CREATE INDEX IF NOT EXISTS idx_transfer_results_job_status ON transfer_results (transfer_job_id, status);

CREATE TABLE IF NOT EXISTS destination_search_cache (
    id UUID PRIMARY KEY,
    destination_platform VARCHAR(32) NOT NULL,
    query_key VARCHAR(512) NOT NULL,
    candidates_json TEXT NOT NULL,
    cached_at TIMESTAMP WITH TIME ZONE NOT NULL,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_search_cache_platform_key UNIQUE (destination_platform, query_key)
);

CREATE INDEX IF NOT EXISTS idx_search_cache_expires_at ON destination_search_cache (expires_at);
