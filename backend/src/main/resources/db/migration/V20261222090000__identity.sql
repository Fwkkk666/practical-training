CREATE TABLE app_user (
    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    username VARCHAR(64) NOT NULL UNIQUE,
    display_name VARCHAR(100) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    password_hash VARCHAR(255) NOT NULL
) DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

CREATE TABLE app_role (
    code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY
);

CREATE TABLE app_user_role (
    user_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    role_code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    PRIMARY KEY (user_id, role_code),
    FOREIGN KEY (user_id) REFERENCES app_user(id),
    FOREIGN KEY (role_code) REFERENCES app_role(code)
);

INSERT INTO app_role (code) VALUES ('ADVISOR'), ('OPS_REVIEWER'), ('COMMITTEE_REVIEWER'), ('CUSTOMER');
