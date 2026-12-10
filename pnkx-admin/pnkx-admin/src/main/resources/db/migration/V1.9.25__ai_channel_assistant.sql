CREATE TABLE px_ai_channel_binding (
 id BIGINT NOT NULL AUTO_INCREMENT,
 provider VARCHAR(32) NOT NULL,
 external_subject VARCHAR(128) NOT NULL,
 owner_id BIGINT NOT NULL,
 status VARCHAR(16) NOT NULL DEFAULT 'active',
 bound_at DATETIME(3) NULL,
 unbound_at DATETIME(3) NULL,
 create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 PRIMARY KEY (id),
 UNIQUE KEY uk_ai_channel_binding (provider, external_subject)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE px_ai_channel_binding_code (
 id BIGINT NOT NULL AUTO_INCREMENT,
 owner_id BIGINT NOT NULL,
 provider VARCHAR(32) NOT NULL,
 external_subject VARCHAR(128) NOT NULL,
 code_hash CHAR(64) NOT NULL,
 expires_at DATETIME(3) NOT NULL,
 used_at DATETIME(3) NULL,
 attempts INT NOT NULL DEFAULT 0,
 create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 PRIMARY KEY (id),
 KEY ix_ai_channel_code (provider, external_subject, expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE px_ai_channel_event (
 id BIGINT NOT NULL AUTO_INCREMENT,
 provider VARCHAR(32) NOT NULL,
 bot_id VARCHAR(64) NOT NULL,
 event_id VARCHAR(128) NOT NULL,
 event_hash CHAR(64) NOT NULL,
 status VARCHAR(16) NOT NULL DEFAULT 'received',
 reply_status VARCHAR(16) NULL,
 create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 PRIMARY KEY (id),
 UNIQUE KEY uk_ai_channel_event (provider, bot_id, event_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
