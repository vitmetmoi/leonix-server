-- Voiceover TTS config & audio URLs for Phong Cach scenes (H2 & PostgreSQL compatible)

ALTER TABLE style_scenes ADD COLUMN IF NOT EXISTS voice_enabled BOOLEAN DEFAULT FALSE NOT NULL;
ALTER TABLE style_scenes ADD COLUMN IF NOT EXISTS voice_config_json TEXT;
ALTER TABLE style_scenes ADD COLUMN IF NOT EXISTS voice_audio_url VARCHAR(500);
