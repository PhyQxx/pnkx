-- Server-owned AgentState and a fenced lease shared by application instances.
CREATE TABLE px_ai_agent_session (
 owner_id VARCHAR(64) NOT NULL,
 session_id VARCHAR(64) NOT NULL,
 epoch BIGINT NOT NULL DEFAULT 0,
 state_version BIGINT NOT NULL DEFAULT 0,
 display_cursor BIGINT NOT NULL DEFAULT 0,
 state_json MEDIUMTEXT NULL,
 last_plan_id VARCHAR(64) NULL,
 lease_token VARCHAR(64) NULL,
 lease_until DATETIME(6) NULL,
 active_turn_id VARCHAR(64) NULL,
 update_time DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 PRIMARY KEY(owner_id,session_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
CREATE TABLE px_ai_agent_turn (
 owner_id VARCHAR(64) NOT NULL,
 session_id VARCHAR(64) NOT NULL,
 turn_id VARCHAR(64) NOT NULL,
 epoch BIGINT NOT NULL,
 input_hash CHAR(64) NOT NULL,
 status VARCHAR(16) NOT NULL,
 response_json MEDIUMTEXT NULL,
 create_time DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 PRIMARY KEY(owner_id,session_id,turn_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
CREATE TABLE px_ai_agent_archive (
 id VARCHAR(64) NOT NULL PRIMARY KEY,
 owner_id VARCHAR(64) NOT NULL,
 session_id VARCHAR(64) NOT NULL,
 messages_json MEDIUMTEXT NOT NULL,
 create_time DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 KEY ix_agent_archive(owner_id,session_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
ALTER TABLE px_ai_chat_message
 ADD COLUMN turn_id VARCHAR(64) NULL,
 ADD UNIQUE KEY uk_chat_turn(owner_id,session_id,turn_id,role);
