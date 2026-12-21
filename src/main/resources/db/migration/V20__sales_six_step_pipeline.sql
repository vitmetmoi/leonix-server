-- LeoNix Video Bán Hàng AI (/studio/sales): 6-step Production Pipeline & TVC Consistency
-- Compatible with PostgreSQL 14+ and H2 Database

ALTER TABLE sales_storyboards ADD COLUMN IF NOT EXISTS current_step VARCHAR(32) DEFAULT 'concept' NOT NULL;
ALTER TABLE sales_storyboards ADD COLUMN IF NOT EXISTS selected_concept_id VARCHAR(64);
ALTER TABLE sales_storyboards ADD COLUMN IF NOT EXISTS concepts_json TEXT;
ALTER TABLE sales_storyboards ADD COLUMN IF NOT EXISTS tvc_settings_json TEXT;
