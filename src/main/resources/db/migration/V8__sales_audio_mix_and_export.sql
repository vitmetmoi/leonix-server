-- LeoNix Video Bán Hàng AI (/studio/sales): Server-side FFmpeg BGM volume & multi-scene final export
-- Compatible with PostgreSQL 14+ and H2 Database

ALTER TABLE sales_storyboards ADD COLUMN IF NOT EXISTS bgm_volume DOUBLE PRECISION DEFAULT 0.20 NOT NULL;
ALTER TABLE sales_storyboards ADD COLUMN IF NOT EXISTS final_video_url VARCHAR(500);
ALTER TABLE sales_storyboards ADD COLUMN IF NOT EXISTS final_video_error TEXT;
