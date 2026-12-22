CREATE TABLE sign_order (
    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    customer_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    product_id VARCHAR(64) NOT NULL,
    product_version VARCHAR(64) NOT NULL,
    product_name VARCHAR(128) NOT NULL,
    customer_risk_level VARCHAR(4) NOT NULL,
    product_risk_level VARCHAR(4) NOT NULL,
    term_matched BOOLEAN NOT NULL,
    types_matched BOOLEAN NOT NULL,
    suitability_result VARCHAR(16) NOT NULL,
    idempotency_key VARCHAR(64) NOT NULL,
    receipt_code VARCHAR(64) NOT NULL,
    receipt_message VARCHAR(255) NOT NULL,
    status VARCHAR(16) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    UNIQUE KEY uq_sign_order_idempotency (customer_id, idempotency_key),
    UNIQUE KEY uq_sign_order_product_version (customer_id, product_id, product_version),
    KEY idx_sign_order_customer_created (customer_id, created_at),
    CONSTRAINT fk_sign_order_customer FOREIGN KEY (customer_id) REFERENCES app_user(id)
) DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

CREATE TABLE sign_order_confirmation (
    order_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    confirmation_code VARCHAR(40) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    confirmation_title VARCHAR(128) NOT NULL,
    agreed_at DATETIME(6) NOT NULL,
    PRIMARY KEY (order_id, confirmation_code),
    CONSTRAINT fk_sign_order_confirmation_order
        FOREIGN KEY (order_id) REFERENCES sign_order(id) ON DELETE CASCADE
) DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
