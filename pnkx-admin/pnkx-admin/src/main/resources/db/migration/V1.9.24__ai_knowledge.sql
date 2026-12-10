CREATE TABLE px_ai_knowledge_document (
 id BIGINT NOT NULL AUTO_INCREMENT,
 doc_id VARCHAR(64) NOT NULL,
 scope VARCHAR(16) NOT NULL,
 source_type VARCHAR(32) NOT NULL,
 source_id VARCHAR(64) NOT NULL,
 owner_id BIGINT NULL,
 title VARCHAR(255) NOT NULL,
 source_version VARCHAR(64) NOT NULL,
 content_hash CHAR(64) NOT NULL,
 index_state VARCHAR(16) NOT NULL DEFAULT 'pending',
 chunk_count INT NOT NULL DEFAULT 0,
 truncated TINYINT NOT NULL DEFAULT 0,
 create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 PRIMARY KEY (id),
 UNIQUE KEY uk_ai_knowledge_doc (scope, source_type, source_id),
 KEY ix_ai_knowledge_doc_owner (owner_id, index_state)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE px_ai_knowledge_chunk (
 id BIGINT NOT NULL AUTO_INCREMENT,
 doc_id VARCHAR(64) NOT NULL,
 ordinal INT NOT NULL,
 heading_path VARCHAR(255) NULL,
 text MEDIUMTEXT NOT NULL,
 hash CHAR(64) NOT NULL,
 source_version VARCHAR(64) NOT NULL,
 create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 PRIMARY KEY (id),
 UNIQUE KEY uk_ai_knowledge_chunk (doc_id, ordinal, source_version),
 KEY ix_ai_knowledge_chunk_doc (doc_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE px_ai_knowledge_outbox (
 id BIGINT NOT NULL AUTO_INCREMENT,
 source_type VARCHAR(32) NOT NULL,
 source_id VARCHAR(64) NOT NULL,
 target_version VARCHAR(64) NOT NULL,
 action VARCHAR(16) NOT NULL,
 status VARCHAR(16) NOT NULL DEFAULT 'pending',
 attempts INT NOT NULL DEFAULT 0,
 last_error VARCHAR(255) NULL,
 next_retry_at DATETIME(3) NULL,
 create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 PRIMARY KEY (id),
 UNIQUE KEY uk_ai_knowledge_outbox (source_type, source_id, target_version, action),
 KEY ix_ai_knowledge_outbox_status (status, next_retry_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
