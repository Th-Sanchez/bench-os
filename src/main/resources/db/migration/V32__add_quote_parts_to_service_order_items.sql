ALTER TABLE service_order_items
    ADD COLUMN IF NOT EXISTS quote_parts TEXT;
