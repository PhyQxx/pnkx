CREATE TABLE px_ai_plan_dependency (
 id BIGINT NOT NULL AUTO_INCREMENT,
 plan_id VARCHAR(64) NOT NULL,
 step_key VARCHAR(64) NOT NULL,
 field_name VARCHAR(64) NOT NULL,
 parent_step_key VARCHAR(64) NOT NULL,
 output_key VARCHAR(32) NOT NULL,
 snapshot_output_key VARCHAR(32) NULL,
 snapshot_field VARCHAR(64) NULL,
 create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 PRIMARY KEY (id),
 UNIQUE KEY uk_ai_plan_dependency (plan_id, step_key, field_name),
 KEY ix_ai_plan_dependency_parent (plan_id, parent_step_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

ALTER TABLE px_operation_step
 ADD COLUMN step_key VARCHAR(64) NULL,
 ADD COLUMN execution_input_hash CHAR(64) NULL,
 ADD KEY ix_plan_step_key (plan_id, step_key);

ALTER TABLE px_ai_plan_context
 ADD COLUMN protocol_version VARCHAR(8) NULL;
