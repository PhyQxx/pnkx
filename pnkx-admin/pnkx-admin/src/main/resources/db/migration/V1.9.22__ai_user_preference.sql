-- A6: user-confirmed long-term preferences. Explicit confirmation only; deletion keeps a
-- minimal tombstone (value cleared) and bumps the per-user memory version so old injections
-- stop immediately. Deleted preferences never auto-restore from expiry.

CREATE TABLE px_ai_user_preference (
 id BIGINT NOT NULL AUTO_INCREMENT,
 owner_id BIGINT NOT NULL,
 namespace VARCHAR(32) NOT NULL,
 pref_key VARCHAR(64) NOT NULL,
 pref_value VARCHAR(500) NOT NULL,
 revision BIGINT NOT NULL DEFAULT 0,
 source VARCHAR(16) NOT NULL DEFAULT 'manual',
 confirmed_at DATETIME(3) NULL,
 expires_at DATETIME(3) NULL,
 deleted_at DATETIME(3) NULL,
 injection_enabled TINYINT NOT NULL DEFAULT 1,
 create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 PRIMARY KEY (id),
 UNIQUE KEY uk_ai_user_preference (owner_id, namespace, pref_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- 预览：绑定用户与请求，短时有效，确认幂等；模型没有免确认的 memory_write 工具。
CREATE TABLE px_ai_preference_preview (
 id VARCHAR(64) NOT NULL PRIMARY KEY,
 owner_id BIGINT NOT NULL,
 namespace VARCHAR(32) NOT NULL,
 pref_key VARCHAR(64) NOT NULL,
 pref_value VARCHAR(500) NOT NULL,
 value_hash CHAR(64) NOT NULL,
 request_id VARCHAR(64) NULL,
 status VARCHAR(16) NOT NULL DEFAULT 'pending',
 confirmed_preference_id BIGINT NULL,
 expires_at DATETIME(3) NOT NULL,
 create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 KEY ix_ai_preference_preview_owner (owner_id, create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- memoryVersion 按用户保存：删除偏好时递增，注入方据此放弃旧版本上下文。
CREATE TABLE px_ai_preference_memory (
 owner_id BIGINT NOT NULL PRIMARY KEY,
 memory_version BIGINT NOT NULL DEFAULT 0,
 injection_enabled TINYINT NOT NULL DEFAULT 1,
 update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
