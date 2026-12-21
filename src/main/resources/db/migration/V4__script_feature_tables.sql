-- LeoNix AI Script Writer: Config & Request History Tables
-- Compatible with PostgreSQL 14+ and H2 Database

CREATE TABLE IF NOT EXISTS script_configs (
    id BIGSERIAL PRIMARY KEY,
    config_key VARCHAR(64) DEFAULT 'DEFAULT' NOT NULL UNIQUE,
    model_id VARCHAR(150) DEFAULT 'gemini-2.5-flash' NOT NULL,
    provider VARCHAR(60) DEFAULT 'OPENAI_COMPATIBLE' NOT NULL,
    endpoint_url VARCHAR(500) DEFAULT 'https://generativelanguage.googleapis.com/v1beta/openai/chat/completions' NOT NULL,
    api_key_encrypted VARCHAR(500),
    cost_credits DECIMAL(12, 2) DEFAULT 2000.00 NOT NULL,
    temperature DOUBLE PRECISION DEFAULT 0.75 NOT NULL,
    max_tokens INT DEFAULT 4096 NOT NULL,
    timeout_ms INT DEFAULT 60000 NOT NULL,
    base_system_prompt TEXT,
    style_prompts_json TEXT,
    is_active BOOLEAN DEFAULT TRUE NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL
);

CREATE TABLE IF NOT EXISTS script_history (
    id BIGSERIAL PRIMARY KEY,
    request_uuid VARCHAR(64) NOT NULL UNIQUE,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    user_email VARCHAR(150) NOT NULL,
    story TEXT NOT NULL,
    narration_style VARCHAR(64) NOT NULL,
    narration_style_label VARCHAR(200),
    custom_style_prompt TEXT,
    language VARCHAR(10) DEFAULT 'vi' NOT NULL,
    model_id VARCHAR(150),
    provider VARCHAR(60),
    resolved_system_prompt TEXT,
    generated_title VARCHAR(300),
    generated_script TEXT,
    word_count INT DEFAULT 0 NOT NULL,
    sources_json TEXT,
    cost_credits DECIMAL(12, 2) DEFAULT 0.00 NOT NULL,
    refunded BOOLEAN DEFAULT FALSE NOT NULL,
    status VARCHAR(20) DEFAULT 'PROCESSING' NOT NULL,
    error_message TEXT,
    duration_ms BIGINT,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL,
    finished_at TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_script_history_user_created ON script_history(user_id, created_at);
CREATE INDEX IF NOT EXISTS idx_script_history_status ON script_history(status);
CREATE INDEX IF NOT EXISTS idx_script_history_created ON script_history(created_at);
