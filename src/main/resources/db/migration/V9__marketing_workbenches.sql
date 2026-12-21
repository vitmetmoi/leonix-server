-- Shared Marketing Workbenches: Banner AI, Threads Video, Faceless Video, Style Scenes (143 Styles)
-- Compatible with PostgreSQL 14+ and H2 Database

CREATE TABLE IF NOT EXISTS marketing_feature_configs (
    id BIGSERIAL PRIMARY KEY,
    config_key VARCHAR(64) NOT NULL UNIQUE,
    banner_brief_cost DECIMAL(12, 2) DEFAULT 500.00 NOT NULL,
    thread_caption_cost DECIMAL(12, 2) DEFAULT 233.00 NOT NULL,
    phongcach_scene_cost DECIMAL(12, 2) DEFAULT 50.00 NOT NULL,
    banner_recommended_model_id VARCHAR(150) DEFAULT 'openai-compatible-image',
    pexels_api_key_encrypted VARCHAR(500),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL
);

CREATE TABLE IF NOT EXISTS marketing_workspace_drafts (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    workspace_key VARCHAR(64) NOT NULL,
    project_id BIGINT,
    draft_json TEXT NOT NULL,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL,
    UNIQUE (user_id, workspace_key)
);

CREATE INDEX IF NOT EXISTS idx_marketing_drafts_user_key ON marketing_workspace_drafts(user_id, workspace_key);

CREATE TABLE IF NOT EXISTS workspace_runs (
    id BIGSERIAL PRIMARY KEY,
    run_uuid VARCHAR(64) NOT NULL UNIQUE,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    kind VARCHAR(40) NOT NULL,
    status VARCHAR(30) DEFAULT 'QUEUED' NOT NULL,
    stage VARCHAR(40) DEFAULT 'writing' NOT NULL,
    input_json TEXT,
    stream_text TEXT,
    result_json TEXT,
    cost_credits DECIMAL(12, 2) DEFAULT 0.00 NOT NULL,
    refunded BOOLEAN DEFAULT FALSE NOT NULL,
    error_message TEXT,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL,
    finished_at TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_workspace_runs_user_kind ON workspace_runs(user_id, kind, created_at);

CREATE TABLE IF NOT EXISTS style_scenes (
    id BIGSERIAL PRIMARY KEY,
    scene_uuid VARCHAR(64) NOT NULL UNIQUE,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    template_id VARCHAR(16) NOT NULL,
    template_name VARCHAR(200),
    title VARCHAR(255) NOT NULL,
    content_text TEXT NOT NULL,
    duration_seconds INT DEFAULT 8 NOT NULL,
    music_enabled BOOLEAN DEFAULT TRUE NOT NULL,
    sfx_enabled BOOLEAN DEFAULT TRUE NOT NULL,
    music_track_id VARCHAR(64),
    html_code TEXT NOT NULL,
    repairs_left INT DEFAULT 2 NOT NULL,
    exported_clip_url VARCHAR(500),
    status VARCHAR(30) DEFAULT 'READY' NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_style_scenes_user_created ON style_scenes(user_id, created_at);
