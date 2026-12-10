CREATE TABLE px_ai_knowledge_vector (
 id BIGINT NOT NULL AUTO_INCREMENT,
 doc_id VARCHAR(64) NOT NULL,
 ordinal INT NOT NULL,
 embedding MEDIUMTEXT NOT NULL,
 dims INT NOT NULL,
 model VARCHAR(64) NOT NULL,
 index_version VARCHAR(32) NOT NULL,
 create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 PRIMARY KEY (id),
 UNIQUE KEY uk_ai_knowledge_vector (doc_id, ordinal, index_version),
 KEY ix_ai_knowledge_vector_ver (index_version, dims)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
