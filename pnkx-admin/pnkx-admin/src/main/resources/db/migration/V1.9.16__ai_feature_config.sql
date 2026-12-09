-- Empty JSON inherits deployment defaults until the first save in AI configuration.
INSERT INTO sys_config(config_name,config_key,config_value,config_type,create_by,create_time,remark)
SELECT 'AI功能配置','ai.agent.features','{}','Y','system',NOW(),'由AI配置的功能配置页维护；保存后新请求即时生效'
WHERE NOT EXISTS (SELECT 1 FROM sys_config WHERE config_key='ai.agent.features');

-- Keep existing menu IDs, route paths and role bindings.
UPDATE sys_menu SET menu_name='AI配置'
WHERE component='px/life/aiModel/index' OR (path='aiModel' AND menu_name IN ('AI模型配置','AI模型','AI 模型配置'));
