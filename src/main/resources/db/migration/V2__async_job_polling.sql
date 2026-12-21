ALTER TABLE ai_jobs ADD COLUMN IF NOT EXISTS upstream_endpoint_id BIGINT;
CREATE INDEX IF NOT EXISTS idx_ai_jobs_polling ON ai_jobs(status, worker_task_id);
