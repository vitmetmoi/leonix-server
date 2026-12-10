-- Add SePay webhook metadata fields and idempotent unique constraint on sepay_id
-- Compatible with PostgreSQL 14+ and H2 Database

ALTER TABLE payments ADD COLUMN IF NOT EXISTS sepay_id BIGINT;
ALTER TABLE payments ADD COLUMN IF NOT EXISTS gateway VARCHAR(60);
ALTER TABLE payments ADD COLUMN IF NOT EXISTS code VARCHAR(100);
ALTER TABLE payments ADD COLUMN IF NOT EXISTS reference_code VARCHAR(120);
ALTER TABLE payments ADD COLUMN IF NOT EXISTS transfer_type VARCHAR(20);
ALTER TABLE payments ADD COLUMN IF NOT EXISTS accumulated DECIMAL(15, 2);
ALTER TABLE payments ADD COLUMN IF NOT EXISTS sub_account VARCHAR(50);
ALTER TABLE payments ADD COLUMN IF NOT EXISTS transaction_date VARCHAR(60);
ALTER TABLE payments ADD COLUMN IF NOT EXISTS raw_content TEXT;
ALTER TABLE payments ADD COLUMN IF NOT EXISTS description TEXT;

CREATE UNIQUE INDEX IF NOT EXISTS uq_payments_sepay_id ON payments(sepay_id);
