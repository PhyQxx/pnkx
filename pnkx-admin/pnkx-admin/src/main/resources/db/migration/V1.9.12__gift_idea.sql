-- ============================================================
-- V1.9.12 礼物想法（gift_plan）
--   极简的「礼物想法」域：承载 AI 给出的礼物建议与人工录入的想法，记录预算与状态。
--   其余全部编排既有能力：纪念日窗口、预算余额、记账关联、筹备待办。
--   状态单向流转 idea → decided → purchased → given，允许跨级；不回退。
--   风格：CREATE TABLE IF NOT EXISTS + INSERT ... WHERE NOT EXISTS 幂等，可重复执行。
-- ============================================================

CREATE TABLE IF NOT EXISTS px_gift_idea (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  name VARCHAR(100) NOT NULL COMMENT '礼物名称',
  recipient VARCHAR(50) NULL COMMENT '送予对象',
  commemoration_id BIGINT NULL COMMENT '关联纪念日 px_commemoration_day.id（可空）',
  occurrence_date DATE NOT NULL COMMENT '目标日期（纪念日当天）',
  budget_amount DECIMAL(18,2) NULL COMMENT '预算金额',
  status VARCHAR(20) NOT NULL DEFAULT 'idea' COMMENT '状态：idea想法 decided已定 purchased已购买 given已送出',
  bookkeeping_record_id BIGINT NULL COMMENT '实购后关联的记账单',
  remark VARCHAR(500) NULL COMMENT '备注',
  del_flag CHAR(1) NOT NULL DEFAULT '0' COMMENT '删除标志（0存在 2删除）',
  create_by VARCHAR(64) NULL COMMENT '创建者',
  create_time DATETIME NULL COMMENT '创建时间',
  update_by VARCHAR(64) NULL COMMENT '更新者',
  update_time DATETIME NULL COMMENT '更新时间',
  KEY idx_occurrence (occurrence_date),
  KEY idx_status (status),
  KEY idx_commemoration (commemoration_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin COMMENT='礼物想法';

-- ------------------------------------------------------------
-- 菜单：PC 端「礼物准备」挂「生活助手」目录 + 按钮权限 + App 入口
-- ------------------------------------------------------------
INSERT INTO `sys_menu`(`menu_name`, `parent_id`, `order_num`, `path`, `component`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `remark`, `is_app`, `app_path`)
SELECT '礼物准备',
       (SELECT menu_id FROM `sys_menu` WHERE `menu_name` = '生活助手' AND `menu_type` = 'M' LIMIT 1),
       13,
       'gift',
       'px/life/gift/index',
       1, 0, 'C', '0', '0', 'px:life:gift:list', 'star', 'admin', NOW(),
       '礼物想法、预算与准备进度', '1', '/pages_life/gift/index'
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'px:life:gift:list');

INSERT INTO `sys_menu`(`menu_name`, `parent_id`, `order_num`, `path`, `component`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `remark`)
SELECT '礼物查询', (SELECT menu_id FROM `sys_menu` WHERE `perms` = 'px:life:gift:list' LIMIT 1), 1, '', NULL, 1, 0, 'F', '0', '0', 'px:life:gift:query', '#', 'admin', NOW(), ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'px:life:gift:query');
INSERT INTO `sys_menu`(`menu_name`, `parent_id`, `order_num`, `path`, `component`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `remark`)
SELECT '礼物新增', (SELECT menu_id FROM `sys_menu` WHERE `perms` = 'px:life:gift:list' LIMIT 1), 2, '', NULL, 1, 0, 'F', '0', '0', 'px:life:gift:add', '#', 'admin', NOW(), ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'px:life:gift:add');
INSERT INTO `sys_menu`(`menu_name`, `parent_id`, `order_num`, `path`, `component`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `remark`)
SELECT '礼物修改', (SELECT menu_id FROM `sys_menu` WHERE `perms` = 'px:life:gift:list' LIMIT 1), 3, '', NULL, 1, 0, 'F', '0', '0', 'px:life:gift:edit', '#', 'admin', NOW(), ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'px:life:gift:edit');
INSERT INTO `sys_menu`(`menu_name`, `parent_id`, `order_num`, `path`, `component`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `remark`)
SELECT '礼物删除', (SELECT menu_id FROM `sys_menu` WHERE `perms` = 'px:life:gift:list' LIMIT 1), 4, '', NULL, 1, 0, 'F', '0', '0', 'px:life:gift:remove', '#', 'admin', NOW(), ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'px:life:gift:remove');
