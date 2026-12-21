-- Configurable credit cost for AI Voice emotion cue enhancement
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS voice_emotion_cost DECIMAL(12, 2) NOT NULL DEFAULT 99.00;
