-- Speech-to-Text (STT) configuration fields for /studio/dub & /studio/dub/batch
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS stt_endpoint_url VARCHAR(500);
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS stt_api_key_encrypted VARCHAR(500);
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS stt_model VARCHAR(120) NOT NULL DEFAULT 'whisper-1';
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS stt_cost_per_minute DECIMAL(12, 2) NOT NULL DEFAULT 0.00;
