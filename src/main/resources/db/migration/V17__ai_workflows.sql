-- AI Workflow Canvas & AI Editor pricing configuration tables
-- Compatible with PostgreSQL 14+ and H2 Database

CREATE TABLE IF NOT EXISTS ai_workflows (
    id BIGSERIAL PRIMARY KEY,
    workflow_uuid VARCHAR(64) NOT NULL UNIQUE,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    project_id BIGINT,
    title VARCHAR(255) NOT NULL,
    nodes_json TEXT NOT NULL,
    edges_json TEXT NOT NULL,
    viewport_json TEXT,
    final_video_url VARCHAR(500),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_ai_workflows_user_proj ON ai_workflows(user_id, project_id);

ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS workflow_ai_cost_per_scene DECIMAL(12, 2) NOT NULL DEFAULT 99.00;
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS workflow_edit_cost DECIMAL(12, 2) NOT NULL DEFAULT 149.00;
ALTER TABLE marketing_feature_configs ADD COLUMN IF NOT EXISTS ai_editor_plan_cost DECIMAL(12, 2) NOT NULL DEFAULT 490.00;
