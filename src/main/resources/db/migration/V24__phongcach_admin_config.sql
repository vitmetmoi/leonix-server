-- Dedicated AI Gateway model & LLM settings for /studio/phongcach
-- Compatible with PostgreSQL 14+ and H2 Database
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS phongcach_model_id VARCHAR(150);
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS phongcach_temperature DOUBLE PRECISION NOT NULL DEFAULT 0.75;
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS phongcach_max_tokens INT NOT NULL DEFAULT 8192;
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS phongcach_timeout_ms INT NOT NULL DEFAULT 120000;
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS phongcach_system_prompt_extra TEXT;
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS phongcach_is_active BOOLEAN NOT NULL DEFAULT TRUE;
