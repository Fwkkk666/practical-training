-- 客户端读取的当前发布版本。由发布方原子更新产品和目标成分。
CREATE TABLE market_product (
    id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    code VARCHAR(32) NOT NULL UNIQUE,
    name VARCHAR(80) NOT NULL,
    product_type VARCHAR(40) NOT NULL,
    risk CHAR(2) NOT NULL,
    version INT NOT NULL CHECK (version > 0),
    synced_version INT,
    status VARCHAR(20) NOT NULL,
    materials_ready BOOLEAN NOT NULL DEFAULT FALSE,
    sale_open BOOLEAN NOT NULL DEFAULT FALSE,
    listed_at DATE,
    effective_at DATE NOT NULL,
    cash DECIMAL(5,2) NOT NULL CHECK (cash BETWEEN 0 AND 100),
    minimum DECIMAL(18,2) NOT NULL,
    daily_limit DECIMAL(18,2) NOT NULL,
    strategy TEXT NOT NULL,
    feature TEXT NOT NULL,
    manager TEXT NOT NULL,
    hours TEXT NOT NULL,
    fee TEXT NOT NULL,
    warning TEXT NOT NULL,
    source_label VARCHAR(128) NOT NULL,
    benchmark_name VARCHAR(80) NOT NULL,
    current_segment INT NOT NULL DEFAULT 1,
    CHECK (minimum > 0 AND daily_limit >= minimum)
);

CREATE TABLE market_target (
    product_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    version INT NOT NULL,
    code VARCHAR(32) NOT NULL,
    name VARCHAR(80) NOT NULL,
    category VARCHAR(40) NOT NULL,
    weight DECIMAL(5,2) NOT NULL CHECK (weight > 0 AND weight <= 100),
    PRIMARY KEY (product_id, version, code),
    FOREIGN KEY (product_id) REFERENCES market_product(id)
);

-- 非估值日不写入，缺失估值保留当日空值。退出再投入时切换 segment。
CREATE TABLE market_valuation (
    product_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    segment INT NOT NULL,
    valued_at DATE NOT NULL,
    nav DECIMAL(22,12),
    benchmark DECIMAL(22,12),
    PRIMARY KEY (product_id, segment, valued_at),
    FOREIGN KEY (product_id) REFERENCES market_product(id)
);

CREATE TABLE market_report (
    id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    product_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    customer_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    valued_at DATE NOT NULL,
    cash DECIMAL(5,2) CHECK (cash BETWEEN 0 AND 100),
    agreement_active BOOLEAN NOT NULL DEFAULT FALSE,
    disclosure_allowed BOOLEAN NOT NULL DEFAULT FALSE,
    released_at TIMESTAMP NULL,
    expires_at TIMESTAMP NULL,
    UNIQUE (customer_id, product_id, valued_at),
    FOREIGN KEY (product_id) REFERENCES market_product(id),
    FOREIGN KEY (customer_id) REFERENCES app_user(id)
);

CREATE TABLE market_position (
    report_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    code VARCHAR(32) NOT NULL,
    name VARCHAR(80) NOT NULL,
    weight DECIMAL(5,2) CHECK (weight BETWEEN 0 AND 100),
    PRIMARY KEY (report_id, code),
    FOREIGN KEY (report_id) REFERENCES market_report(id)
);
