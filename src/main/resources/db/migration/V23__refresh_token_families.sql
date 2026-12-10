-- Preserve active legacy cookies as independent sessions. Historical rotation links
-- were never stored and cannot be reconstructed; all future rotations keep family_id.
ALTER TABLE refresh_tokens ADD COLUMN family_id UUID;
UPDATE refresh_tokens SET family_id = id;
ALTER TABLE refresh_tokens ALTER COLUMN family_id SET NOT NULL;
CREATE INDEX idx_refresh_tokens_family ON refresh_tokens (family_id);
