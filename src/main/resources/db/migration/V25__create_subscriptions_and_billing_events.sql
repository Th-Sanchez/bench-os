CREATE TABLE tenant_subscriptions (
    id                      UUID         PRIMARY KEY,
    tenant_id               UUID         NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    plan_code               VARCHAR(32)  NOT NULL DEFAULT 'TRIAL',
    status                  VARCHAR(32)  NOT NULL DEFAULT 'TRIALING',
    billing_exempt          BOOLEAN      NOT NULL DEFAULT FALSE,
    max_active_users        INT          NOT NULL DEFAULT 5,
    trial_ends_at           TIMESTAMPTZ,
    current_period_start    TIMESTAMPTZ,
    current_period_end      TIMESTAMPTZ,
    grace_period_ends_at    TIMESTAMPTZ,
    canceled_at             TIMESTAMPTZ,
    gateway_provider        VARCHAR(32)  NOT NULL DEFAULT 'MANUAL',
    gateway_customer_id     VARCHAR(120),
    gateway_subscription_id VARCHAR(120),
    latest_invoice_url      VARCHAR(500),
    created_at              TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at              TIMESTAMPTZ  NOT NULL DEFAULT NOW(),

    CONSTRAINT uq_tenant_subscriptions_tenant UNIQUE (tenant_id),
    CONSTRAINT chk_tenant_subscriptions_max_users CHECK (max_active_users >= 1)
);

CREATE INDEX idx_tenant_subscriptions_status_trial
    ON tenant_subscriptions (status, trial_ends_at);

CREATE INDEX idx_tenant_subscriptions_gateway_sub
    ON tenant_subscriptions (gateway_provider, gateway_subscription_id)
    WHERE gateway_subscription_id IS NOT NULL;

CREATE TABLE billing_webhook_events (
    id                UUID         PRIMARY KEY,
    provider          VARCHAR(32)  NOT NULL,
    external_event_id VARCHAR(160) NOT NULL,
    event_type        VARCHAR(80)  NOT NULL,
    payload_json      TEXT         NOT NULL,
    status            VARCHAR(24)  NOT NULL DEFAULT 'PROCESSED',
    error_message     VARCHAR(500),
    processed_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),

    CONSTRAINT uq_billing_webhook_provider_event UNIQUE (provider, external_event_id)
);

-- Backfill existing workshops with a 14-day trial so no live workshop is disrupted on deploy
INSERT INTO tenant_subscriptions (
    id,
    tenant_id,
    plan_code,
    status,
    billing_exempt,
    max_active_users,
    trial_ends_at,
    gateway_provider,
    created_at,
    updated_at
)
SELECT
    gen_random_uuid(),
    t.id,
    'TRIAL',
    'TRIALING',
    FALSE,
    5,
    NOW() + INTERVAL '14 days',
    'MANUAL',
    NOW(),
    NOW()
FROM tenants t
LEFT JOIN tenant_subscriptions s ON s.tenant_id = t.id
WHERE s.id IS NULL;
