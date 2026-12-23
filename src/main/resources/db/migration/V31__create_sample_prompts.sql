-- Curated public prompt examples and their source media.
CREATE TABLE IF NOT EXISTS sample_prompts (
    id BIGSERIAL PRIMARY KEY,
    title VARCHAR(200) NOT NULL,
    category VARCHAR(60) NOT NULL,
    service_type VARCHAR(20) NOT NULL,
    prompt TEXT NOT NULL,
    model_name VARCHAR(120),
    aspect_ratio VARCHAR(30),
    media_url VARCHAR(1000),
    media_type VARCHAR(20) NOT NULL,
    source_url VARCHAR(1000),
    source_page_url VARCHAR(500),
    workbench_url VARCHAR(500),
    source_author VARCHAR(200),
    source_license VARCHAR(1000),
    slug VARCHAR(220) NOT NULL UNIQUE,
    is_published BOOLEAN NOT NULL DEFAULT TRUE,
    display_order INT NOT NULL DEFAULT 0,
    likes_count INT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_sample_prompts_catalog ON sample_prompts(category, service_type, is_published, display_order);
CREATE INDEX IF NOT EXISTS idx_sample_prompts_search ON sample_prompts(title, slug);
