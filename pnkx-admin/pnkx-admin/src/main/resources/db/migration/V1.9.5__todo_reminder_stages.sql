-- ============================================================
-- V1.9.5 待办提醒改为按节点触发
--   旧任务 pxTask.toDoReminder 每 4 小时整点扫描，只要待办处于「距结束不到 4 小时」
--   到「超时 3 天内」，每轮都发一封邮件，提醒时刻与待办自身的时间没有关系。
--   现在待办按自身计划时间展开成提醒节点（开始 / 到期 / 到期后 1小时、12小时、24小时、3天、7天），
--   写入 px_life_reminder（stage 标记节点），由统一提醒引擎 lifeReminderTask.dispatch 到点投递。
-- ============================================================

-- 提醒节点：custom 为用户在「设置提醒」里绑定的自定义提醒（存量数据全部归为此类）
ALTER TABLE px_life_reminder
    ADD COLUMN stage VARCHAR(32) NOT NULL DEFAULT 'custom'
        COMMENT '提醒节点：custom 自定义；start 待办开始；due 待办到期；overdue:N 到期后第 N 分钟' AFTER lead_minutes;

INSERT INTO `sys_config`(`config_name`, `config_key`, `config_value`, `config_type`, `create_by`, `create_time`, `remark`)
SELECT '待办超时提醒节点(分钟)', 'sys.todo.remind.overdue.steps', '60,720,1440,4320,10080', 'Y', 'admin', NOW(), '待办结束后的提醒时间点（距结束的分钟数，逗号分隔），默认 1小时、12小时、24小时、3天、7天；最后一个节点之后不再提醒'
WHERE NOT EXISTS (SELECT 1 FROM `sys_config` WHERE `config_key` = 'sys.todo.remind.overdue.steps');

-- 旧任务的参数与任务一并下线
DELETE FROM `sys_config` WHERE `config_key` IN ('sys.todo.remind.hours.before', 'sys.todo.remind.stop.days.after');
DELETE FROM `sys_job` WHERE `invoke_target` LIKE 'pxTask.toDoReminder%';

-- 统一提醒调度改为每分钟：节点到点后最多延迟 1 分钟投递
UPDATE `sys_job` SET `cron_expression` = '0 * * * * ?',
                     `remark` = '每分钟扫描到期提醒并分发（待办按开始/到期/超时节点触发；站内+推送+邮件）'
WHERE `invoke_target` = 'lifeReminderTask.dispatch';
