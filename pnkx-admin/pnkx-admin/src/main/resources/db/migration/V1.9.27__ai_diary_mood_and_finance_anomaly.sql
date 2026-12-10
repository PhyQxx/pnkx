CREATE TABLE px_ai_diary_mood_trend (
 id BIGINT NOT NULL AUTO_INCREMENT,
 diary_id BIGINT NOT NULL,
 owner_id BIGINT NOT NULL,
 mood_score INT NOT NULL,
 themes VARCHAR(255) NULL,
 summary VARCHAR(500) NULL,
 model VARCHAR(64) NULL,
 analyzed_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 PRIMARY KEY (id),
 UNIQUE KEY uk_diary_mood (diary_id),
 KEY ix_diary_mood_owner (owner_id, analyzed_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE px_ai_finance_anomaly (
 id BIGINT NOT NULL AUTO_INCREMENT,
 owner_id BIGINT NOT NULL,
 period VARCHAR(16) NOT NULL,
 anomaly_type VARCHAR(32) NOT NULL,
 description VARCHAR(500) NOT NULL,
 record_id BIGINT NULL,
 amount DECIMAL(18,2) NULL,
 model VARCHAR(64) NULL,
 analyzed_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 PRIMARY KEY (id),
 KEY ix_finance_anomaly_owner (owner_id, period)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
