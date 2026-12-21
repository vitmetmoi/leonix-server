-- AI Providers registry (replacing plain-text provider on ai_models) & Voice Library storage
-- Compatible with PostgreSQL 14+ and H2 Database

CREATE TABLE IF NOT EXISTS ai_providers (
    id VARCHAR(64) PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    subtitle VARCHAR(200),
    description TEXT,
    logo_url VARCHAR(500),
    tone_hex VARCHAR(20) DEFAULT '#8ec8ff',
    service_types VARCHAR(100) NOT NULL DEFAULT 'IMAGE,VIDEO',
    is_free BOOLEAN NOT NULL DEFAULT FALSE,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    display_order INT NOT NULL DEFAULT 0,

    -- Voice & Upstream Parameter Settings
    speed_min DOUBLE PRECISION NOT NULL DEFAULT 0.5,
    speed_max DOUBLE PRECISION NOT NULL DEFAULT 2.0,
    speed_default DOUBLE PRECISION NOT NULL DEFAULT 1.0,
    speed_step DOUBLE PRECISION NOT NULL DEFAULT 0.05,
    speed_param_name VARCHAR(64) NOT NULL DEFAULT 'speed',

    supports_pitch BOOLEAN NOT NULL DEFAULT FALSE,
    pitch_min INT NOT NULL DEFAULT -12,
    pitch_max INT NOT NULL DEFAULT 12,
    pitch_default INT NOT NULL DEFAULT 0,
    pitch_step INT NOT NULL DEFAULT 1,
    pitch_param_name VARCHAR(64) NOT NULL DEFAULT 'pitch',

    supports_emotions BOOLEAN NOT NULL DEFAULT FALSE,
    emotions_json TEXT,
    languages_json TEXT,
    voice_sync_url VARCHAR(500),
    voice_sync_api_key_encrypted VARCHAR(500),

    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- Seed core providers (Voice + Image/Video)
INSERT INTO ai_providers (
    id, name, subtitle, description, tone_hex, service_types, is_free, is_active, display_order,
    speed_min, speed_max, speed_default, speed_step, speed_param_name,
    supports_pitch, pitch_min, pitch_max, pitch_default, pitch_step, pitch_param_name,
    supports_emotions, emotions_json, languages_json
)
SELECT
    'elevenlabs',
    'ElevenLabs',
    'Biểu cảm tốt nhất',
    'Mô hình TTS tự nhiên hàng đầu, hỗ trợ Eleven v3 (10 cảm xúc) & Flash v2.5.',
    '#f97316',
    'VOICE',
    FALSE,
    TRUE,
    1,
    0.7, 1.2, 1.0, 0.05, 'speed',
    FALSE, -12, 12, 0, 1, 'pitch',
    TRUE,
    '["None","Happy","Sad","Angry","Excited","Anxious","Calm","Curious","Grief","Whisper"]',
    '[{"code":"vi","label":"Tiếng Việt"},{"code":"en","label":"English"},{"code":"ja","label":"日本語"},{"code":"ko","label":"한국어"},{"code":"zh","label":"中文"},{"code":"fr","label":"Français"},{"code":"de","label":"Deutsch"},{"code":"es","label":"Español"}]'
WHERE NOT EXISTS (SELECT 1 FROM ai_providers WHERE id = 'elevenlabs');

INSERT INTO ai_providers (
    id, name, subtitle, description, tone_hex, service_types, is_free, is_active, display_order,
    speed_min, speed_max, speed_default, speed_step, speed_param_name,
    supports_pitch, pitch_min, pitch_max, pitch_default, pitch_step, pitch_param_name,
    supports_emotions, emotions_json, languages_json
)
SELECT
    'minimax',
    'MiniMax',
    'Nhanh · Đa ngôn ngữ',
    'Speech 2.8 Turbo & HD tốc độ cao, hỗ trợ tinh chỉnh Cao độ và 8 sắc thái cảm xúc.',
    '#e2167e',
    'VOICE,VIDEO',
    FALSE,
    TRUE,
    2,
    0.5, 2.0, 1.0, 0.05, 'speed',
    TRUE, -12, 12, 0, 1, 'pitch',
    TRUE,
    '["None","Happy","Sad","Angry","Fearful","Disgusted","Surprised","Calm"]',
    '[{"code":"vi","label":"Tiếng Việt"},{"code":"en","label":"English"},{"code":"zh","label":"中文"},{"code":"ja","label":"日本語"},{"code":"ko","label":"한국어"},{"code":"th","label":"ภาษาไทย"},{"code":"id","label":"Bahasa Indonesia"}]'
WHERE NOT EXISTS (SELECT 1 FROM ai_providers WHERE id = 'minimax');

INSERT INTO ai_providers (
    id, name, subtitle, description, tone_hex, service_types, is_free, is_active, display_order,
    speed_min, speed_max, speed_default, speed_step, speed_param_name,
    supports_pitch, pitch_min, pitch_max, pitch_default, pitch_step, pitch_param_name,
    supports_emotions, emotions_json, languages_json
)
SELECT
    'leonix-free',
    'LeoNix Free',
    'Miễn phí · Cơ bản',
    'Giọng đọc & timing phụ đề miễn phí tích hợp sẵn cho quy trình dựng video nhanh.',
    '#22d3ee',
    'VOICE',
    TRUE,
    TRUE,
    3,
    0.5, 2.0, 1.0, 0.05, 'speed',
    TRUE, -12, 12, 0, 1, 'pitch',
    FALSE,
    '[]',
    '[{"code":"vi","label":"Tiếng Việt"},{"code":"en","label":"English"}]'
WHERE NOT EXISTS (SELECT 1 FROM ai_providers WHERE id = 'leonix-free');

INSERT INTO ai_providers (id, name, subtitle, tone_hex, service_types, is_free, is_active, display_order)
SELECT 'google', 'Google AI', 'Gemini / Veo / Imagen', '#3b82f6', 'IMAGE,VIDEO,SCRIPT', FALSE, TRUE, 4
WHERE NOT EXISTS (SELECT 1 FROM ai_providers WHERE id = 'google');

INSERT INTO ai_providers (id, name, subtitle, tone_hex, service_types, is_free, is_active, display_order)
SELECT 'xai', 'xAI', 'Grok Imagine Video & Image', '#8b5cf6', 'IMAGE,VIDEO', FALSE, TRUE, 5
WHERE NOT EXISTS (SELECT 1 FROM ai_providers WHERE id = 'xai');

INSERT INTO ai_providers (id, name, subtitle, tone_hex, service_types, is_free, is_active, display_order)
SELECT 'kling', 'Kling AI', 'Kling Video Studio', '#10b981', 'VIDEO', FALSE, TRUE, 6
WHERE NOT EXISTS (SELECT 1 FROM ai_providers WHERE id = 'kling');

INSERT INTO ai_providers (id, name, subtitle, tone_hex, service_types, is_free, is_active, display_order)
SELECT 'bfl', 'Black Forest Labs', 'FLUX Image Series', '#06b6d4', 'IMAGE', FALSE, TRUE, 7
WHERE NOT EXISTS (SELECT 1 FROM ai_providers WHERE id = 'bfl');

INSERT INTO ai_providers (id, name, subtitle, tone_hex, service_types, is_free, is_active, display_order)
SELECT 'openai', 'OpenAI', 'Sora / GPT / DALL·E', '#14b8a6', 'IMAGE,VIDEO,SCRIPT', FALSE, TRUE, 8
WHERE NOT EXISTS (SELECT 1 FROM ai_providers WHERE id = 'openai');

INSERT INTO ai_providers (id, name, subtitle, tone_hex, service_types, is_free, is_active, display_order)
SELECT 'jencastudio', 'Jenca Studio', 'Upstream Unified Gateway', '#f59e0b', 'IMAGE,VIDEO,VOICE', FALSE, TRUE, 9
WHERE NOT EXISTS (SELECT 1 FROM ai_providers WHERE id = 'jencastudio');

-- Backfill any existing distinct provider strings from ai_models
INSERT INTO ai_providers (id, name, service_types, is_active, display_order)
SELECT DISTINCT LOWER(TRIM(provider)), TRIM(provider), 'IMAGE,VIDEO,VOICE', TRUE, 50
FROM ai_models
WHERE provider IS NOT NULL
  AND TRIM(provider) <> ''
  AND NOT EXISTS (
      SELECT 1 FROM ai_providers p WHERE p.id = LOWER(TRIM(ai_models.provider))
  );

-- Replace text column `provider` on `ai_models` with FK `provider_id`
ALTER TABLE ai_models ADD COLUMN IF NOT EXISTS provider_id VARCHAR(64);

UPDATE ai_models
SET provider_id = CASE
    WHEN provider IS NULL OR TRIM(provider) = '' THEN 'jencastudio'
    ELSE LOWER(TRIM(provider))
END
WHERE provider_id IS NULL;

ALTER TABLE ai_models ALTER COLUMN provider_id SET NOT NULL;
ALTER TABLE ai_models ADD CONSTRAINT fk_ai_models_provider FOREIGN KEY (provider_id) REFERENCES ai_providers(id);
CREATE INDEX IF NOT EXISTS idx_ai_models_provider ON ai_models(provider_id);
ALTER TABLE ai_models DROP COLUMN IF EXISTS provider;

-- Store managed Voices per AI Provider
CREATE TABLE IF NOT EXISTS ai_voices (
    id BIGSERIAL PRIMARY KEY,
    provider_id VARCHAR(64) NOT NULL REFERENCES ai_providers(id) ON DELETE CASCADE,
    voice_id VARCHAR(150) NOT NULL,
    name VARCHAR(200) NOT NULL,
    language VARCHAR(50),
    gender VARCHAR(50),
    age VARCHAR(50),
    category VARCHAR(100),
    tag VARCHAR(300),
    description TEXT,
    preview_url VARCHAR(600),
    preview_image_url VARCHAR(600),
    default_speed DOUBLE PRECISION,
    default_pitch INT,
    is_default BOOLEAN NOT NULL DEFAULT FALSE,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    sort_order INT NOT NULL DEFAULT 0,
    source VARCHAR(30) NOT NULL DEFAULT 'MANUAL',
    extra_params_json TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_ai_voices_provider_voice UNIQUE (provider_id, voice_id)
);

CREATE INDEX IF NOT EXISTS idx_ai_voices_provider_active ON ai_voices(provider_id, is_active, sort_order);

-- Seed built-in voices for leonix-free so free provider works out of the box
INSERT INTO ai_voices (provider_id, voice_id, name, language, gender, age, category, tag, is_default, is_active, sort_order, source)
SELECT 'leonix-free', 'ngoc_lam', 'Ngọc Lam', 'vi', 'Female', 'Young', 'Conversational', 'Nữ miền Bắc · Truyền cảm', TRUE, TRUE, 1, 'MANUAL'
WHERE NOT EXISTS (SELECT 1 FROM ai_voices WHERE provider_id = 'leonix-free' AND voice_id = 'ngoc_lam');

INSERT INTO ai_voices (provider_id, voice_id, name, language, gender, age, category, tag, is_default, is_active, sort_order, source)
SELECT 'leonix-free', 'nam_khanh', 'Nam Khánh', 'vi', 'Male', 'Middle-aged', 'Narration', 'Nam miền Nam · Trầm ấm', TRUE, TRUE, 2, 'MANUAL'
WHERE NOT EXISTS (SELECT 1 FROM ai_voices WHERE provider_id = 'leonix-free' AND voice_id = 'nam_khanh');

INSERT INTO ai_voices (provider_id, voice_id, name, language, gender, age, category, tag, is_default, is_active, sort_order, source)
SELECT 'leonix-free', 'thu_trang', 'Thu Trang', 'vi', 'Female', 'Young', 'Social media', 'Nữ miền Nam · Năng động', TRUE, TRUE, 3, 'MANUAL'
WHERE NOT EXISTS (SELECT 1 FROM ai_voices WHERE provider_id = 'leonix-free' AND voice_id = 'thu_trang');

INSERT INTO ai_voices (provider_id, voice_id, name, language, gender, age, category, tag, is_default, is_active, sort_order, source)
SELECT 'leonix-free', 'tuan_dung', 'Tuấn Dũng', 'vi', 'Male', 'Middle-aged', 'News', 'Nam miền Bắc · Tin tức', TRUE, TRUE, 4, 'MANUAL'
WHERE NOT EXISTS (SELECT 1 FROM ai_voices WHERE provider_id = 'leonix-free' AND voice_id = 'tuan_dung');

INSERT INTO ai_voices (provider_id, voice_id, name, language, gender, age, category, tag, is_default, is_active, sort_order, source)
SELECT 'leonix-free', 'mai_huong', 'Mai Hương', 'vi', 'Female', 'Middle-aged', 'Storytelling', 'Nữ miền Trung · Kể chuyện', TRUE, TRUE, 5, 'MANUAL'
WHERE NOT EXISTS (SELECT 1 FROM ai_voices WHERE provider_id = 'leonix-free' AND voice_id = 'mai_huong');
