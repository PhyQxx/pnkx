-- Agent drafts are bound to the authenticated owner, chat session and immutable plan revision.
-- Kept separate from legacy pending-action Redis keys; no business data is modified here.
CREATE TABLE px_ai_plan_context (
 plan_id VARCHAR(64) NOT NULL PRIMARY KEY,
 owner_id VARCHAR(64) NOT NULL,
 session_id VARCHAR(64) NOT NULL,
 request_id VARCHAR(64) NOT NULL,
 request_key CHAR(64) NOT NULL,
 payload_hash CHAR(64) NOT NULL,
 revision BIGINT NOT NULL,
 create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 UNIQUE KEY uk_ai_plan_request(owner_id,session_id,request_key),
 KEY ix_ai_plan_session(owner_id,session_id,create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
