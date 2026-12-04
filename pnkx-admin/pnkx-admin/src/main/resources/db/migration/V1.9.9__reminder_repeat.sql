-- ============================================================
-- V1.9.9 统一提醒引擎支持周期提醒（每天 / 每周 / 每月）
--   px_life_reminder 原先只能表达一次性时刻。周期提醒沿用同一行：投递完成后由引擎把
--   remind_time 滚动到下一次（lifeReminderTask.dispatch），不预生成多行，
--   last_triggered_time 防重发语义不变。
--   存量行 repeat_type='none'，引擎对 none 行的行为完全不变。
-- ============================================================

ALTER TABLE px_life_reminder
    ADD COLUMN repeat_type VARCHAR(10) NOT NULL DEFAULT 'none'
        COMMENT '重复类型：none 不重复；daily 每天；weekly 每周；monthly 每月' AFTER stage,
    ADD COLUMN repeat_interval INT NOT NULL DEFAULT 1
        COMMENT '重复间隔数：daily 每 N 天；weekly 每 N 周；monthly 每 N 月' AFTER repeat_type,
    ADD COLUMN repeat_days VARCHAR(20) DEFAULT NULL
        COMMENT 'weekly: 1-7 逗号分隔（周一至周日）；monthly: 日号 1-31 逗号分隔' AFTER repeat_interval,
    -- 自定义提醒没有来源实体（source_id 记 0），标题需要一个落点
    ADD COLUMN title VARCHAR(100) DEFAULT NULL
        COMMENT '自定义提醒标题（source_type=custom 时使用）' AFTER repeat_days;
