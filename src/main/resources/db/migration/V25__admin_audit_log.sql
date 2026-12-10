-- Every state-changing admin/editor request. The request body is not stored: it may hold personal data.
CREATE TABLE admin_audit_log (
    id         BIGSERIAL PRIMARY KEY,
    actor_id   UUID         REFERENCES users(id) ON DELETE SET NULL,
    method     VARCHAR(10)  NOT NULL,
    path       VARCHAR(500) NOT NULL,
    status     SMALLINT     NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_admin_audit_log_created ON admin_audit_log (created_at DESC, id DESC);
