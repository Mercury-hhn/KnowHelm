ALTER TABLE notice
    ADD COLUMN IF NOT EXISTS priority VARCHAR(20) NOT NULL DEFAULT 'NORMAL';

UPDATE notice
SET priority = 'NORMAL'
WHERE priority IS NULL OR TRIM(priority) = '';
