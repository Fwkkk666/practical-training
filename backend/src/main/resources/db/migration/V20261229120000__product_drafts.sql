CREATE TABLE fund_pool (
    code VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    name VARCHAR(64) NOT NULL,
    category VARCHAR(16) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE
) DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

CREATE TABLE portfolio_product (
    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    code VARCHAR(20) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
    owner_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    name VARCHAR(20) NOT NULL,
    risk_level CHAR(2) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    strategy_code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    feature_code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    status VARCHAR(24) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    version INT NOT NULL,
    import_source_type VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NULL,
    import_source_code VARCHAR(40) CHARACTER SET ascii COLLATE ascii_bin NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT fk_portfolio_product_owner FOREIGN KEY (owner_id) REFERENCES app_user(id),
    INDEX idx_portfolio_product_owner (owner_id, updated_at)
) DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

CREATE TABLE portfolio_product_config (
    product_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    cash_weight DECIMAL(5,2) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT fk_portfolio_product_config_product
        FOREIGN KEY (product_id) REFERENCES portfolio_product(id) ON DELETE CASCADE
) DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

CREATE TABLE portfolio_product_config_fund (
    product_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    fund_code VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    fund_name VARCHAR(64) NOT NULL,
    category VARCHAR(16) NOT NULL,
    weight DECIMAL(5,2) NOT NULL,
    PRIMARY KEY (product_id, fund_code),
    CONSTRAINT fk_portfolio_config_fund_product
        FOREIGN KEY (product_id) REFERENCES portfolio_product(id) ON DELETE CASCADE
) DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

INSERT INTO fund_pool (code, name, category, enabled) VALUES
    ('010201', '远山宽基指数', '权益类', TRUE),
    ('010202', '星河红利指数', '权益类', TRUE),
    ('010203', '澄海利率债指数', '债券类', TRUE),
    ('010204', '云帆短债', '债券类', TRUE),
    ('010205', '朝露货币', '货币类', TRUE);
