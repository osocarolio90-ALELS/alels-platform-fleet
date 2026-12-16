-- Per-user read state for existing device events. Event rows remain owned by telemetry_events.
-- A direct event FK is omitted so partition retention can drop old event partitions.
BEGIN;

CREATE TABLE IF NOT EXISTS analytics_notification_reads (
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    company_id BIGINT NOT NULL REFERENCES companies(id) ON DELETE CASCADE,
    device_id BIGINT NOT NULL REFERENCES devices(id) ON DELETE CASCADE,
    event_id BIGINT NOT NULL,
    event_created_at TIMESTAMPTZ NOT NULL,
    read_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (user_id, event_created_at, event_id)
);

CREATE INDEX IF NOT EXISTS idx_analytics_notification_reads_device_user
    ON analytics_notification_reads(company_id, device_id, user_id, read_at DESC);

COMMENT ON TABLE analytics_notification_reads IS
    'User read state for Warning and Urgent telemetry events; orphan rows may be pruned after telemetry event retention.';

COMMIT;
