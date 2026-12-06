-- LeoNix Video Bán Hàng AI (/studio/sales): Editor Drafts & Multi-Scene Storyboards
-- Compatible with PostgreSQL 14+ and H2 Database

CREATE TABLE IF NOT EXISTS sales_editor_drafts (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL UNIQUE REFERENCES users(id) ON DELETE CASCADE,
    draft_json TEXT NOT NULL,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL
);

CREATE TABLE IF NOT EXISTS sales_storyboards (
    id BIGSERIAL PRIMARY KEY,
    storyboard_uuid VARCHAR(64) NOT NULL UNIQUE,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    project_id BIGINT,
    project_name VARCHAR(150),
    product_name VARCHAR(300),
    product_url VARCHAR(1000),
    product_images_json TEXT,
    context_images_json TEXT,
    selling_price VARCHAR(64),
    original_price VARCHAR(64),
    usp_text TEXT,
    script_style VARCHAR(64) NOT NULL,
    template_id VARCHAR(64) NOT NULL,
    template_title VARCHAR(180),
    scene_count INT DEFAULT 1 NOT NULL,
    voice_id VARCHAR(64),
    music_track_json TEXT,
    video_model_id VARCHAR(150) NOT NULL,
    video_model_name VARCHAR(180),
    duration VARCHAR(20),
    resolution VARCHAR(20),
    aspect_ratio VARCHAR(20),
    hook_headline VARCHAR(300),
    generated_by VARCHAR(30) DEFAULT 'TEMPLATE' NOT NULL,
    ai_note TEXT,
    scenes_json TEXT NOT NULL,
    estimated_cost DECIMAL(12, 2) DEFAULT 0.00 NOT NULL,
    status VARCHAR(30) DEFAULT 'DRAFT' NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_sales_storyboards_user_created ON sales_storyboards(user_id, created_at);
CREATE INDEX IF NOT EXISTS idx_sales_storyboards_status ON sales_storyboards(status);
