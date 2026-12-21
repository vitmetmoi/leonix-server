-- Bàn Flow Storyboard tables for /studio/flow
-- Compatible with PostgreSQL 14+ and H2 Database

CREATE TABLE IF NOT EXISTS flow_storyboards (
    id BIGSERIAL PRIMARY KEY,
    flow_uuid VARCHAR(64) NOT NULL UNIQUE,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    project_id BIGINT,
    title VARCHAR(255) NOT NULL,
    final_video_url VARCHAR(500),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_flow_storyboards_user_proj ON flow_storyboards(user_id, project_id);

CREATE TABLE IF NOT EXISTS flow_shots (
    id BIGSERIAL PRIMARY KEY,
    storyboard_id BIGINT NOT NULL REFERENCES flow_storyboards(id) ON DELETE CASCADE,
    shot_order INT DEFAULT 0 NOT NULL,
    title VARCHAR(255) NOT NULL,
    model_id VARCHAR(150),
    mode VARCHAR(32) DEFAULT 't2v' NOT NULL,
    duration VARCHAR(16) DEFAULT '5s' NOT NULL,
    aspect_ratio VARCHAR(16) DEFAULT '16:9' NOT NULL,
    resolution VARCHAR(16) DEFAULT '720p' NOT NULL,
    prompt TEXT,
    reference_images_json TEXT,
    job_uuid VARCHAR(64),
    output_url VARCHAR(500),
    status VARCHAR(32) DEFAULT 'DRAFT' NOT NULL,
    error_message TEXT,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_flow_shots_storyboard ON flow_shots(storyboard_id, shot_order);
