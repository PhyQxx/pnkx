-- A0/A1 first batch: generic run tracking, structured capability records and the report
-- unification tables. New switches default to off; existing rows keep the old read paths.

-- 新能力开关只在参数不存在时初始化关闭值，不覆盖已保存设置。
INSERT INTO sys_config(config_name, config_key, config_value, config_type, create_by, create_time, remark)
SELECT 'AI扩展能力开关', 'ai.agent.capabilities',
       '{"schemaVersion":1,"revision":0,"reportEnabled":false,"analysisEnabled":false,"knowledgeEnabled":false,"structuredEnabled":false,"dependentPlansEnabled":false,"channelAssistantEnabled":false,"channelPublicIds":[],"preferencesEnabled":false,"hybridRetrievalEnabled":false,"userIds":"","profileModelIds":{"report":"","knowledge":"","structured":""}}',
       'Y', 'admin', NOW(), '新Agent能力默认关闭，显式启用才开放；新名单只能收窄旧权限'
FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM sys_config WHERE config_key = 'ai.agent.capabilities');


-- 通用运行记录：只承担追踪/调度，不是第二套会话锁或内容权威。
CREATE TABLE px_ai_run (
 id BIGINT NOT NULL AUTO_INCREMENT,
 actor_key VARCHAR(140) NOT NULL,
 owner_id BIGINT NULL,
 channel VARCHAR(64) NOT NULL,
 request_key CHAR(64) NOT NULL,
 input_hash CHAR(64) NOT NULL,
 profile VARCHAR(64) NOT NULL,
 session_id VARCHAR(64) NULL,
 turn_id VARCHAR(64) NULL,
 status VARCHAR(16) NOT NULL DEFAULT 'running',
 lease_owner VARCHAR(64) NULL,
 lease_until DATETIME(3) NULL,
 heartbeat DATETIME(3) NULL,
 config_version VARCHAR(64) NULL,
 prompt_version VARCHAR(64) NULL,
 schema_version VARCHAR(64) NULL,
 model_id BIGINT NULL,
 deadline_at DATETIME(3) NULL,
 payload_ref VARCHAR(255) NULL,
 result_ref VARCHAR(255) NULL,
 error_code VARCHAR(64) NULL,
 input_tokens BIGINT NULL,
 output_tokens BIGINT NULL,
 usage_source VARCHAR(16) NULL,
 create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 end_time DATETIME(3) NULL,
 PRIMARY KEY (id),
 UNIQUE KEY uk_ai_run_dedup (actor_key, channel, request_key),
 KEY ix_ai_run_owner (owner_id, create_time),
 KEY ix_ai_run_status (status, deadline_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- 运行子步骤：只记录安全名称/状态/耗时/用量，不存原始参数正文。
CREATE TABLE px_ai_run_span (
 id BIGINT NOT NULL AUTO_INCREMENT,
 run_id BIGINT NOT NULL,
 span_id VARCHAR(64) NOT NULL,
 parent_span_id VARCHAR(64) NULL,
 kind VARCHAR(16) NOT NULL,
 safe_name VARCHAR(128) NOT NULL,
 status VARCHAR(16) NOT NULL,
 duration_ms BIGINT NULL,
 input_tokens BIGINT NULL,
 output_tokens BIGINT NULL,
 usage_source VARCHAR(16) NULL,
 cost_estimate DECIMAL(12,4) NULL,
 price_version VARCHAR(32) NULL,
 create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 PRIMARY KEY (id),
 KEY ix_ai_run_span (run_id, create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- 模型能力验证记录（A3）：探测使用合成数据，密钥与完整 endpoint 凭据不入库。
CREATE TABLE px_ai_model_capability (
 id BIGINT NOT NULL AUTO_INCREMENT,
 model_config_id BIGINT NOT NULL,
 config_fingerprint CHAR(64) NOT NULL,
 capability VARCHAR(32) NOT NULL,
 mode VARCHAR(16) NULL,
 status VARCHAR(16) NOT NULL,
 error_code VARCHAR(64) NULL,
 schema_version VARCHAR(64) NULL,
 validated_at DATETIME(3) NULL,
 create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 PRIMARY KEY (id),
 UNIQUE KEY uk_ai_model_capability (model_config_id, config_fingerprint, schema_version, capability)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- 报告运行：owner 维度幂等，报告只生成落库一次。
CREATE TABLE px_ai_report_run (
 id BIGINT NOT NULL AUTO_INCREMENT,
 run_id BIGINT NULL,
 owner_id BIGINT NOT NULL,
 period VARCHAR(16) NOT NULL,
 start_date DATE NOT NULL,
 end_date DATE NOT NULL,
 compare_mode VARCHAR(32) NULL,
 report_type VARCHAR(32) NOT NULL,
 sections VARCHAR(255) NULL,
 scopes VARCHAR(255) NULL,
 request_version VARCHAR(32) NOT NULL DEFAULT 'v1',
 schedule_id VARCHAR(64) NULL,
 idempotency_key CHAR(64) NOT NULL,
 status VARCHAR(16) NOT NULL DEFAULT 'running',
 report_id BIGINT NULL,
 error_code VARCHAR(64) NULL,
 create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 end_time DATETIME(3) NULL,
 PRIMARY KEY (id),
 UNIQUE KEY uk_ai_report_run_owner (owner_id, idempotency_key),
 KEY ix_ai_report_run_run (run_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- 报告证据清单：受限指标与来源版本，不复制完整私密正文。
CREATE TABLE px_ai_report_evidence (
 id BIGINT NOT NULL AUTO_INCREMENT,
 report_id BIGINT NOT NULL,
 evidence_id VARCHAR(64) NOT NULL,
 metric_key VARCHAR(64) NOT NULL,
 metric_value VARCHAR(128) NOT NULL,
 display_unit VARCHAR(16) NULL,
 source_type VARCHAR(32) NOT NULL,
 source_ref VARCHAR(128) NULL,
 source_version VARCHAR(64) NULL,
 range_start DATE NULL,
 range_end DATE NULL,
 create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 PRIMARY KEY (id),
 UNIQUE KEY uk_ai_report_evidence (report_id, evidence_id),
 KEY ix_ai_report_evidence_report (report_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- 旧报告历史扩展：旧行保持可展示，新行携带 run 与证据清单。
ALTER TABLE px_life_report_history
 ADD COLUMN run_id BIGINT NULL,
 ADD COLUMN schema_version VARCHAR(32) NULL,
 ADD COLUMN evidence_manifest MEDIUMTEXT NULL,
 ADD UNIQUE KEY uk_life_report_history_run (run_id);

-- 报告订阅：显式启用后才生成和投递，默认关闭、默认不外发完整私人报告。
CREATE TABLE px_ai_report_subscription (
 id BIGINT NOT NULL AUTO_INCREMENT,
 owner_id BIGINT NOT NULL,
 enabled TINYINT NOT NULL DEFAULT 0,
 period VARCHAR(16) NOT NULL DEFAULT 'week',
 report_type VARCHAR(32) NOT NULL DEFAULT 'summary',
 delivery_enabled TINYINT NOT NULL DEFAULT 0,
 allowed_domains VARCHAR(160) NULL,
 revision BIGINT NOT NULL DEFAULT 0,
 next_run_date DATE NULL,
 create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 PRIMARY KEY (id),
 UNIQUE KEY uk_ai_report_subscription_owner (owner_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- 投递记录：生成成功不等于发送成功；发送在事务外由渠道服务处理。
CREATE TABLE px_ai_report_delivery (
 id BIGINT NOT NULL AUTO_INCREMENT,
 report_id BIGINT NOT NULL,
 channel VARCHAR(32) NOT NULL,
 recipient_ref VARCHAR(255) NOT NULL,
 stable_message_id VARCHAR(128) NULL,
 status VARCHAR(16) NOT NULL DEFAULT 'pending',
 attempts INT NOT NULL DEFAULT 0,
 lease_owner VARCHAR(64) NULL,
 lease_until DATETIME(3) NULL,
 last_error VARCHAR(255) NULL,
 create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 PRIMARY KEY (id),
 UNIQUE KEY uk_ai_report_delivery (report_id, channel, recipient_ref(191))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
