-- Add optional feature image / avatar URL to ai_models
ALTER TABLE ai_models ADD COLUMN IF NOT EXISTS avatar_url VARCHAR(500);
