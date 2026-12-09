-- A plan step key is longer than a client UUID (plan:<uuid>:<step>).
ALTER TABLE px_book MODIFY COLUMN client_uuid VARCHAR(64) DEFAULT NULL COMMENT '客户端或操作计划幂等键';
