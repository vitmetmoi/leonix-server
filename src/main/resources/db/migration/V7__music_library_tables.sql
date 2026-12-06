-- Free To Use Music Catalog, Categories (Mood / Genre / Use-Case) & User Favorites
-- Compatible with PostgreSQL 14+ and H2 Database

CREATE TABLE IF NOT EXISTS music_categories (
    id VARCHAR(64) PRIMARY KEY,
    category_type VARCHAR(20) NOT NULL,
    name VARCHAR(100) NOT NULL,
    description TEXT,
    thumbnail_url VARCHAR(500),
    views BIGINT DEFAULT 0 NOT NULL,
    track_count INT DEFAULT 0 NOT NULL,
    display_order INT DEFAULT 0 NOT NULL,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL
);

CREATE TABLE IF NOT EXISTS music_tracks (
    id VARCHAR(64) PRIMARY KEY,
    source VARCHAR(40) DEFAULT 'FREETOUSE' NOT NULL,
    title VARCHAR(255) NOT NULL,
    artist VARCHAR(255) NOT NULL,
    cover_url VARCHAR(500),
    cover_md_url VARCHAR(500),
    audio_url VARCHAR(500) NOT NULL,
    duration DOUBLE PRECISION DEFAULT 0 NOT NULL,
    genre VARCHAR(120),
    mood VARCHAR(120),
    primary_use_case VARCHAR(120),
    moods_json TEXT,
    genres_json TEXT,
    use_cases_json TEXT,
    tags_json TEXT,
    waveform_json TEXT,
    is_premium BOOLEAN DEFAULT FALSE NOT NULL,
    is_active BOOLEAN DEFAULT TRUE NOT NULL,
    staff_order INT DEFAULT 0 NOT NULL,
    views BIGINT DEFAULT 0 NOT NULL,
    plays BIGINT DEFAULT 0 NOT NULL,
    likes BIGINT DEFAULT 0 NOT NULL,
    downloads BIGINT DEFAULT 0 NOT NULL,
    release_date TIMESTAMP,
    attribution_text VARCHAR(500),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL
);

CREATE TABLE IF NOT EXISTS music_track_categories (
    id BIGSERIAL PRIMARY KEY,
    track_id VARCHAR(64) NOT NULL REFERENCES music_tracks(id) ON DELETE CASCADE,
    category_id VARCHAR(64) NOT NULL REFERENCES music_categories(id) ON DELETE CASCADE,
    UNIQUE (track_id, category_id)
);

CREATE TABLE IF NOT EXISTS music_user_favorites (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    track_id VARCHAR(64) NOT NULL REFERENCES music_tracks(id) ON DELETE CASCADE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL,
    UNIQUE (user_id, track_id)
);

CREATE INDEX IF NOT EXISTS idx_music_categories_type ON music_categories(category_type, display_order);
CREATE INDEX IF NOT EXISTS idx_music_tracks_active_premium ON music_tracks(is_active, is_premium);
CREATE INDEX IF NOT EXISTS idx_music_tracks_mood_genre ON music_tracks(mood, genre);
CREATE INDEX IF NOT EXISTS idx_music_track_categories_cat ON music_track_categories(category_id);
CREATE INDEX IF NOT EXISTS idx_music_favorites_user ON music_user_favorites(user_id);
