-- Persist full request audit details (endpoint, params, body, masked API key, upstream response)
-- Compatible with PostgreSQL 14+ and H2 Database

CREATE TABLE IF NOT EXISTS ai_request_history (
    id BIGSERIAL PRIMARY KEY,
    job_uuid VARCHAR(64) NOT NULL UNIQUE,
    user_email VARCHAR(255),
    model_id VARCHAR(120),
    service_type VARCHAR(20),
    upstream_name VARCHAR(255),
    upstream_endpoint_id BIGINT,
    status VARCHAR(30),
    duration_ms BIGINT,
    cost_credits DECIMAL(12, 2),
    output_url VARCHAR(500),
    created_at TIMESTAMP NOT NULL,
    completed_at TIMESTAMP NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_req_history_created ON ai_request_history(created_at);
CREATE INDEX IF NOT EXISTS idx_req_history_service ON ai_request_history(service_type);

ALTER TABLE ai_request_history ADD COLUMN IF NOT EXISTS input_mode VARCHAR(40);
ALTER TABLE ai_request_history ADD COLUMN IF NOT EXISTS http_method VARCHAR(16);
ALTER TABLE ai_request_history ADD COLUMN IF NOT EXISTS request_endpoint VARCHAR(500);
ALTER TABLE ai_request_history ADD COLUMN IF NOT EXISTS upstream_endpoint VARCHAR(500);
ALTER TABLE ai_request_history ADD COLUMN IF NOT EXISTS worker_task_id VARCHAR(120);
ALTER TABLE ai_request_history ADD COLUMN IF NOT EXISTS request_params TEXT;
ALTER TABLE ai_request_history ADD COLUMN IF NOT EXISTS request_body TEXT;
ALTER TABLE ai_request_history ADD COLUMN IF NOT EXISTS api_key_masked VARCHAR(120);
ALTER TABLE ai_request_history ADD COLUMN IF NOT EXISTS upstream_response TEXT;

CREATE INDEX IF NOT EXISTS idx_req_history_completed ON ai_request_history(completed_at);

CREATE TABLE IF NOT EXISTS ai_request_errors (
    id BIGSERIAL PRIMARY KEY,
    job_uuid VARCHAR(64),
    user_email VARCHAR(255),
    model_id VARCHAR(120),
    service_type VARCHAR(20),
    upstream_name VARCHAR(255),
    request_params TEXT,
    request_body TEXT,
    api_key_masked VARCHAR(120),
    upstream_response TEXT,
    upstream_endpoint VARCHAR(500),
    stage VARCHAR(40) NOT NULL,
    error_message TEXT,
    failed_at TIMESTAMP NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_req_errors_created ON ai_request_errors(failed_at);
CREATE INDEX IF NOT EXISTS idx_req_errors_stage ON ai_request_errors(stage);

ALTER TABLE ai_jobs ADD COLUMN IF NOT EXISTS request_endpoint VARCHAR(500);
ALTER TABLE ai_jobs ADD COLUMN IF NOT EXISTS upstream_name VARCHAR(255);
ALTER TABLE ai_jobs ADD COLUMN IF NOT EXISTS upstream_endpoint VARCHAR(500);
ALTER TABLE ai_jobs ADD COLUMN IF NOT EXISTS http_method VARCHAR(16);
ALTER TABLE ai_jobs ADD COLUMN IF NOT EXISTS request_params TEXT;
ALTER TABLE ai_jobs ADD COLUMN IF NOT EXISTS request_body TEXT;
ALTER TABLE ai_jobs ADD COLUMN IF NOT EXISTS api_key_masked VARCHAR(120);
ALTER TABLE ai_jobs ADD COLUMN IF NOT EXISTS upstream_response TEXT;
