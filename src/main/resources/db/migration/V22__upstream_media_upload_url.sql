ALTER TABLE ai_upstream_endpoints
    ADD COLUMN IF NOT EXISTS media_upload_url VARCHAR(500);
