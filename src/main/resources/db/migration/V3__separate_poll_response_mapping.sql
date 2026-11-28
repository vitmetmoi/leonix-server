ALTER TABLE ai_upstream_endpoints
    ADD COLUMN IF NOT EXISTS poll_response_mapping TEXT NOT NULL DEFAULT '{}';
