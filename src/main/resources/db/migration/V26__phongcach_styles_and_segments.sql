-- Customizable per-style system prompts, custom styles catalog, segmented timelines & partial edit tracking
-- Compatible with PostgreSQL 14+ and H2 Database

CREATE TABLE IF NOT EXISTS style_templates (
    id BIGSERIAL PRIMARY KEY,
    style_code VARCHAR(32) NOT NULL UNIQUE,
    name VARCHAR(200) NOT NULL,
    name_en VARCHAR(200),
    blurb TEXT,
    blurb_en TEXT,
    category VARCHAR(40) DEFAULT 'faceless' NOT NULL,
    genre VARCHAR(150),
    genre_en VARCHAR(150),
    techniques_json TEXT,
    thumbnail_url VARCHAR(500),
    system_prompt TEXT,
    is_builtin BOOLEAN DEFAULT FALSE NOT NULL,
    is_active BOOLEAN DEFAULT TRUE NOT NULL,
    display_order INT DEFAULT 1000 NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_style_templates_active ON style_templates(is_active, category, display_order);

ALTER TABLE style_scenes ADD COLUMN IF NOT EXISTS script_segments_json TEXT;
ALTER TABLE style_scenes ADD COLUMN IF NOT EXISTS script_topic TEXT;
ALTER TABLE style_scenes ADD COLUMN IF NOT EXISTS edit_count INT NOT NULL DEFAULT 0;

ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS phongcach_script_cost DECIMAL(12, 2) NOT NULL DEFAULT 0.00;
