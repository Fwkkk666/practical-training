ALTER TABLE fund_pool
    ADD COLUMN risk_level TINYINT NOT NULL DEFAULT 3,
    ADD COLUMN index_fund BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN authorized BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN admission_ready BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN lock_days INT NOT NULL DEFAULT 0;

UPDATE fund_pool SET index_fund = TRUE WHERE code IN ('010201', '010202', '010203');
UPDATE fund_pool SET risk_level = 2 WHERE code IN ('010203', '010204');
UPDATE fund_pool SET risk_level = 1 WHERE code = '010205';

-- Local training rules, not real fund data. Strategy and feature constraints intersect.
CREATE TABLE portfolio_allocation_rule (
    scope VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    min_count INT NOT NULL,
    max_count INT NOT NULL,
    min_weight DECIMAL(5,2) NOT NULL,
    max_weight DECIMAL(5,2) NOT NULL,
    min_cash DECIMAL(5,2) NOT NULL,
    max_cash DECIMAL(5,2) NOT NULL,
    max_risk TINYINT NOT NULL,
    max_lock_days INT NOT NULL,
    PRIMARY KEY (scope, code)
);

CREATE TABLE portfolio_rule_category (
    scope VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    category VARCHAR(16) NOT NULL,
    PRIMARY KEY (scope, code, category),
    FOREIGN KEY (scope, code) REFERENCES portfolio_allocation_rule(scope, code)
) DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

INSERT INTO portfolio_allocation_rule VALUES
    ('STRATEGY', 'BALANCED', 1, 5, 0.01, 100.00, 0.00, 100.00, 3, 0),
    ('STRATEGY', 'INCOME',   1, 5, 0.01, 100.00, 0.00, 100.00, 2, 0),
    ('STRATEGY', 'DIVIDEND', 1, 5, 0.01, 100.00, 0.00, 100.00, 3, 0),
    ('STRATEGY', 'YUNFAN',   1, 5, 0.01, 100.00, 0.00, 100.00, 5, 0),
    ('FEATURE',  'STABLE',   1, 5, 0.01, 100.00, 0.00, 100.00, 2, 0),
    ('FEATURE',  'BALANCED', 1, 5, 0.01, 100.00, 0.00, 100.00, 3, 0),
    ('FEATURE',  'AGGRESSIVE',1,5,0.01, 100.00, 0.00, 100.00, 5, 0);

INSERT INTO portfolio_rule_category (scope, code, category)
SELECT scope, code, '债券类' FROM portfolio_allocation_rule;
INSERT INTO portfolio_rule_category (scope, code, category)
SELECT scope, code, '货币类' FROM portfolio_allocation_rule;
INSERT INTO portfolio_rule_category (scope, code, category)
SELECT scope, code, '权益类' FROM portfolio_allocation_rule
WHERE NOT (scope = 'STRATEGY' AND code = 'INCOME')
  AND NOT (scope = 'FEATURE' AND code = 'STABLE');

ALTER TABLE portfolio_product_config
    ADD COLUMN concentration_note VARCHAR(1000) NOT NULL DEFAULT '';
