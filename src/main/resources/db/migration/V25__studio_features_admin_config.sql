-- Dedicated Gateway AI Model, pricing, limits & switches for /studio/sales, /studio/banner, /studio/thread, /studio/faceless
-- Compatible with PostgreSQL 14+ and H2 Database

-- Sales (/studio/sales)
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS sales_llm_model_id VARCHAR(150);
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS sales_llm_temperature DOUBLE PRECISION NOT NULL DEFAULT 0.75;
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS sales_llm_max_tokens INT NOT NULL DEFAULT 4096;
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS sales_llm_timeout_ms INT NOT NULL DEFAULT 120000;
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS sales_system_prompt_extra TEXT;
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS sales_default_video_model_id VARCHAR(150);
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS sales_default_image_model_id VARCHAR(150);
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS sales_voice_model_id VARCHAR(150) NOT NULL DEFAULT 'elevenlabs-multilingual-v2';
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS sales_max_scenes INT NOT NULL DEFAULT 4;
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS sales_is_active BOOLEAN NOT NULL DEFAULT TRUE;

-- Banner (/studio/banner)
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS banner_llm_model_id VARCHAR(150);
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS banner_llm_temperature DOUBLE PRECISION NOT NULL DEFAULT 0.75;
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS banner_llm_max_tokens INT NOT NULL DEFAULT 2048;
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS banner_llm_timeout_ms INT NOT NULL DEFAULT 90000;
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS banner_system_prompt_extra TEXT;
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS banner_is_active BOOLEAN NOT NULL DEFAULT TRUE;

-- Threads Video (/studio/thread)
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS thread_llm_model_id VARCHAR(150);
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS thread_llm_temperature DOUBLE PRECISION NOT NULL DEFAULT 0.75;
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS thread_llm_max_tokens INT NOT NULL DEFAULT 2048;
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS thread_llm_timeout_ms INT NOT NULL DEFAULT 90000;
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS thread_prompt_extra TEXT;
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS thread_import_enabled BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS thread_speech_norm_llm_enabled BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS thread_is_active BOOLEAN NOT NULL DEFAULT TRUE;

-- Faceless Video (/studio/faceless)
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS faceless_max_script_chars INT NOT NULL DEFAULT 5000;
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS faceless_segment_max_chars INT NOT NULL DEFAULT 220;
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS faceless_server_render_enabled BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS faceless_ai_assist_enabled BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS faceless_llm_model_id VARCHAR(150);
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS faceless_llm_temperature DOUBLE PRECISION NOT NULL DEFAULT 0.75;
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS faceless_llm_max_tokens INT NOT NULL DEFAULT 2048;
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS faceless_llm_timeout_ms INT NOT NULL DEFAULT 90000;
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS faceless_script_cost DECIMAL(12, 2) NOT NULL DEFAULT 100.00;
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS faceless_prompt_extra TEXT;
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS faceless_is_active BOOLEAN NOT NULL DEFAULT TRUE;
