CREATE TABLE IF NOT EXISTS px_web_push_subscription (
    endpoint_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    owner_id VARCHAR(64) NOT NULL,
    endpoint VARCHAR(3072) NOT NULL,
    public_key VARCHAR(100) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    auth_secret VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    vapid_key_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    last_test_at DATETIME(3) DEFAULT NULL,
    KEY idx_web_push_owner (owner_id, updated_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
