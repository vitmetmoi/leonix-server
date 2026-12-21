-- Add optional SRT transcript storage for asynchronous/synchronous VOICE jobs
ALTER TABLE ai_jobs ADD COLUMN IF NOT EXISTS transcript_srt TEXT;
