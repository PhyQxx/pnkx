-- ============================================================
-- V1.9.28 AI 运行观测（TD-02）：管理菜单（C 类）+ 知识库探针权限（F 类）
--   菜单挂在「AI配置」下（component = px/life/aiModel/index），
--   找不到父菜单时挂顶层；按 perms 去重，不依赖具体 menu_id。
--   子查询包一层派生表以规避 MySQL「不能在 INSERT..SELECT 中引用目标表」限制。
-- ============================================================

INSERT INTO `sys_menu`(`menu_name`, `parent_id`, `order_num`, `path`, `component`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `remark`)
SELECT '运行观测',
       COALESCE((SELECT p.menu_id FROM (SELECT menu_id FROM `sys_menu` WHERE component = 'px/life/aiModel/index' LIMIT 1) p), 0),
       2, 'aiObservability', 'px/ai/observability/index', 1, 0, 'C', '0', '0', 'ai:observability:query', 'monitor', 'admin', NOW(),
       'AI 调用量、Token 消耗、耗时与失败明细（px_ai_run / px_ai_run_span）'
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'ai:observability:query');

-- /ai/knowledge/embedding-probe 接受 ai:knowledge:query 或 ai:observability:query；
-- 此处把 ai:knowledge:query 建为可分配的按钮权限，缺省由观测菜单权限覆盖。
INSERT INTO `sys_menu`(`menu_name`, `parent_id`, `order_num`, `path`, `component`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `remark`)
SELECT '知识库探针',
       COALESCE((SELECT p.menu_id FROM (SELECT menu_id FROM `sys_menu` WHERE component = 'px/life/aiModel/index' LIMIT 1) p), 0),
       3, '', NULL, 1, 0, 'F', '0', '0', 'ai:knowledge:query', '#', 'admin', NOW(),
       '知识库管理查询权限（含 Embedding 端点探针 /ai/knowledge/embedding-probe）'
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'ai:knowledge:query');
