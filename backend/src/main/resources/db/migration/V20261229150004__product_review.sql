-- The submitted version is the advisor's last saved version. Each stage advances
-- portfolio_product.version, while this key and the submitted content stay fixed.
CREATE TABLE review_round (
    product_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    submitted_version INT NOT NULL,
    snapshot JSON NOT NULL,
    submitted_by CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    submitted_at DATETIME(6) NOT NULL,
    initial_by CHAR(36) CHARACTER SET ascii COLLATE ascii_bin,
    initial_at DATETIME(6),
    initial_decision ENUM('APPROVE', 'REJECT'),
    initial_reason VARCHAR(500),
    final_by CHAR(36) CHARACTER SET ascii COLLATE ascii_bin,
    final_at DATETIME(6),
    final_decision ENUM('APPROVE', 'REJECT'),
    final_reason TEXT,
    final_risk CHAR(2),
    PRIMARY KEY (product_id, submitted_version),
    FOREIGN KEY (product_id) REFERENCES portfolio_product(id),
    FOREIGN KEY (submitted_by) REFERENCES app_user(id),
    FOREIGN KEY (initial_by) REFERENCES app_user(id),
    FOREIGN KEY (final_by) REFERENCES app_user(id),
    CHECK (initial_by <> submitted_by),
    CHECK (final_by <> submitted_by AND final_by <> initial_by),
    CHECK (final_by IS NULL OR (initial_decision IS NOT NULL AND initial_decision = 'APPROVE')),
    CHECK (initial_decision <> 'REJECT' OR CHAR_LENGTH(TRIM(COALESCE(initial_reason, ''))) > 0),
    CHECK (final_decision <> 'REJECT' OR CHAR_LENGTH(TRIM(COALESCE(final_reason, ''))) > 0)
) DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

CREATE TABLE review_listing (
    product_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    submitted_version INT NOT NULL,
    version INT NOT NULL,
    listed_at DATETIME(6) NOT NULL,
    synced_version INT,
    published_at DATETIME(6),
    stopped_at DATETIME(6),
    FOREIGN KEY (product_id, submitted_version) REFERENCES review_round(product_id, submitted_version),
    CHECK (published_at IS NULL OR (synced_version IS NOT NULL AND synced_version = version))
);

CREATE TABLE review_listing_event (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    product_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    version INT NOT NULL,
    actor_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin,
    occurred_at DATETIME(6) NOT NULL,
    result ENUM('PUBLISHED', 'SYNC_FAILED', 'STOPPED', 'DELISTED') NOT NULL,
    reason VARCHAR(500) NOT NULL,
    FOREIGN KEY (product_id) REFERENCES review_listing(product_id),
    FOREIGN KEY (actor_id) REFERENCES app_user(id),
    INDEX idx_listing_event_product (product_id, id)
) DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
