-- Add Feature Image / Avatar URL to ai_providers
-- Compatible with PostgreSQL 14+ and H2 Database

ALTER TABLE ai_providers ADD COLUMN IF NOT EXISTS avatar_url VARCHAR(500);

UPDATE ai_providers
SET avatar_url = logo_url
WHERE avatar_url IS NULL AND logo_url IS NOT NULL;
