-- V5: make the sample aircraft serial numbers obviously fictional.
-- The numeric MSNs 9001-9003 from V1 are plausible real A320-family serial numbers, which the
-- synthetic-data rule forbids. Real Airbus MSNs are purely numeric, so a DEMO- prefix can never
-- match one. Everything else refers to aircraft by id, so only this column changes.
UPDATE aircraft SET msn = 'DEMO-' || msn WHERE msn IN ('9001', '9002', '9003');
