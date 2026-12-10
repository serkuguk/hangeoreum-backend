-- Learner reports about broken content. lesson/exercise ids are snapshots (no FK): reports outlive content edits.
CREATE TABLE content_reports (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id     UUID          REFERENCES users(id) ON DELETE SET NULL,
    lesson_id   UUID          NOT NULL,
    exercise_id UUID,
    message     VARCHAR(1000) NOT NULL,
    status      VARCHAR(20)   NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'RESOLVED')),
    created_at  TIMESTAMPTZ   NOT NULL DEFAULT now(),
    resolved_at TIMESTAMPTZ
);
CREATE INDEX idx_content_reports_status_created ON content_reports (status, created_at DESC);
CREATE INDEX idx_content_reports_user_created ON content_reports (user_id, created_at DESC);
