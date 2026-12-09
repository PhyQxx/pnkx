CREATE TABLE IF NOT EXISTS px_personal_export (
 id varchar(36) PRIMARY KEY,
 owner_id varchar(64) NOT NULL,
 request_key varchar(100) NOT NULL,
 format varchar(8) NOT NULL,
 record_count int NOT NULL,
 manifest_json LONGTEXT NOT NULL,
 payload LONGTEXT NOT NULL,
 created_at datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
 expires_at datetime NOT NULL,
 UNIQUE KEY uk_personal_export_request(owner_id,request_key),
 KEY idx_personal_export_expiry(expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户确认的个人导出，短期保留并鉴权下载';
