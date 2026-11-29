ALTER TABLE customers
    ADD COLUMN zip_code VARCHAR(12),
    ADD COLUMN street VARCHAR(160),
    ADD COLUMN street_number VARCHAR(24),
    ADD COLUMN neighborhood VARCHAR(100),
    ADD COLUMN city VARCHAR(100),
    ADD COLUMN state VARCHAR(2),
    ADD COLUMN latitude DOUBLE PRECISION,
    ADD COLUMN longitude DOUBLE PRECISION;

CREATE INDEX idx_customers_tenant_neighborhood
    ON customers (tenant_id, neighborhood)
    WHERE deleted_at IS NULL AND neighborhood IS NOT NULL;
