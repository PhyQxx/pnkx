-- 药箱提醒渠道复用系统既有通知配置：飞书 webhook 走 sys.notify.feishu.enable / sys.notify.feishu.webhook
-- （SysEmailService.sendMail 内置推送），邮件收件人复用家庭群组成员的 sys_user.email。
-- 不再单独维护药箱 webhook/收件人配置，清理 V1.9.6 引入的两个空配置项。
DELETE FROM sys_config WHERE config_key IN ('sys.medicine.webhook.url', 'sys.medicine.notify.emails');
