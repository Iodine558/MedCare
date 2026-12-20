CREATE TABLE IF NOT EXISTS dbo.notification_devices (
    token VARCHAR(1024) PRIMARY KEY,
    account_id BIGINT NOT NULL REFERENCES dbo.accounts(id) ON DELETE CASCADE,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS dbo.notification_deliveries (
    encounter_id BIGINT NOT NULL REFERENCES dbo.encounters(id) ON DELETE CASCADE,
    account_id BIGINT NOT NULL REFERENCES dbo.accounts(id) ON DELETE CASCADE,
    device_token VARCHAR(1024) NOT NULL REFERENCES dbo.notification_devices(token) ON DELETE CASCADE,
    next_attempt_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    delivered_at TIMESTAMP,
    PRIMARY KEY (encounter_id, device_token)
);

CREATE INDEX IF NOT EXISTS notification_deliveries_pending
    ON dbo.notification_deliveries (next_attempt_at) WHERE delivered_at IS NULL;
