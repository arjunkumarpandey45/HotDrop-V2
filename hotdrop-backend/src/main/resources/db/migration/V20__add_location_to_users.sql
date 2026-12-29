ALTER TABLE users
    ADD COLUMN IF NOT EXISTS location VARCHAR(150) DEFAULT 'India';

UPDATE users
SET location = 'India'
WHERE location IS NULL OR BTRIM(location) = '';
