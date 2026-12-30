-- Unknown metadata must never grant admission implicitly. Keep prior migrations immutable.
ALTER TABLE fund_pool
    ALTER COLUMN risk_level SET DEFAULT 0,
    ALTER COLUMN authorized SET DEFAULT FALSE,
    ALTER COLUMN admission_ready SET DEFAULT FALSE,
    ADD COLUMN opening_arrangement VARCHAR(255) NOT NULL DEFAULT '',
    ADD COLUMN risk_notice VARCHAR(500) NOT NULL DEFAULT '';

-- The previous migration's defaults cannot prove an existing non-sample record was verified.
-- Preserve its data/configuration, but require explicit re-verification before new admission.
UPDATE fund_pool SET risk_level = 0, authorized = FALSE, admission_ready = FALSE
WHERE code NOT IN ('010201', '010202', '010203', '010204', '010205');

-- These five local training samples have known metadata. Preserve explicit revocations.
UPDATE fund_pool
SET risk_level = CASE code
        WHEN '010201' THEN 3 WHEN '010202' THEN 3
        WHEN '010203' THEN 2 WHEN '010204' THEN 2 WHEN '010205' THEN 1 END,
    authorized = CASE WHEN authorized = TRUE THEN TRUE ELSE FALSE END,
    admission_ready = CASE WHEN admission_ready = TRUE THEN TRUE ELSE FALSE END
WHERE code IN ('010201', '010202', '010203', '010204', '010205');
