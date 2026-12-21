-- AI Editor projects table for /studio/ai-editor
-- Compatible with PostgreSQL 14+ and H2 Database

CREATE TABLE IF NOT EXISTS ai_editor_projects (
    id BIGSERIAL PRIMARY KEY,
    editor_uuid VARCHAR(64) NOT NULL UNIQUE,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    project_id BIGINT,
    title VARCHAR(255) NOT NULL,
    prompt TEXT,
    aspect_ratio VARCHAR(16) NOT NULL DEFAULT '9:16',
    target_duration VARCHAR(16) NOT NULL DEFAULT 'auto',
    style VARCHAR(64) NOT NULL DEFAULT 'auto',
    enable_voiceover BOOLEAN NOT NULL DEFAULT FALSE,
    enable_subtitles BOOLEAN NOT NULL DEFAULT TRUE,
    enable_bgm BOOLEAN NOT NULL DEFAULT TRUE,
    keep_original_audio BOOLEAN NOT NULL DEFAULT TRUE,
    source_media_json TEXT NOT NULL,
    edl_json TEXT,
    output_video_url VARCHAR(500),
    srt_content TEXT,
    status VARCHAR(32) NOT NULL DEFAULT 'DRAFT',
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_ai_editor_projects_user ON ai_editor_projects(user_id, updated_at);
