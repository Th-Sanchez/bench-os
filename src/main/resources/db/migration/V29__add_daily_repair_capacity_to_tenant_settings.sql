ALTER TABLE tenant_settings
    ADD COLUMN daily_repair_capacity INT;

ALTER TABLE tenant_settings
    ADD CONSTRAINT ck_tenant_settings_daily_repair_capacity
        CHECK (daily_repair_capacity IS NULL OR daily_repair_capacity >= 1);
