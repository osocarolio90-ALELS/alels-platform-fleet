BEGIN;
CREATE TABLE analytics_runs (
    id UUID PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    device_id BIGINT NOT NULL REFERENCES devices(id),
    imei VARCHAR(32) NOT NULL,
    user_id BIGINT NOT NULL REFERENCES users(id),
    period_start TIMESTAMPTZ NOT NULL,
    period_end TIMESTAMPTZ NOT NULL CHECK (period_end > period_start),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    snapshot JSONB NOT NULL CHECK (jsonb_typeof(snapshot) = 'object')
);
CREATE INDEX idx_analytics_runs_scope ON analytics_runs(company_id, device_id, imei, user_id, created_at DESC, id);
COMMIT;
