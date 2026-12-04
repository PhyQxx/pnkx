-- ============================================================
-- V1.9.11 家庭库存（食材 / 日用品）
--   整体同构家庭药箱（V1.9.6）：px_inventory_item 库存项 / px_inventory_flow 库存流水。
--   库存由流水驱动：库存项上的 current_stock 是事务内同步维护的冗余列，仅用于查询加速；
--   流水不可删除，纠错一律走 adjust 盘点校正。
--   与药箱的差异：数量用 DECIMAL(10,2)（支持 0.5 盒）；保质期可空（日用品可不填）；
--   流水带来源（manual 手工 / shopping_batch 购物结算入库 / ai 助手）。
--   附带：品类/位置字典、提醒阈值参数、PC+App 菜单、效期提醒定时任务(默认暂停)。
--   风格：CREATE TABLE IF NOT EXISTS + INSERT ... WHERE NOT EXISTS 幂等，可重复执行。
-- ============================================================

-- ------------------------------------------------------------
-- 1. 库存项
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS px_inventory_item (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  name VARCHAR(100) NOT NULL COMMENT '名称',
  unit VARCHAR(20) NULL COMMENT '单位（袋/瓶/盒/个）',
  category VARCHAR(50) NULL COMMENT '品类（字典 px_inventory_category）',
  location VARCHAR(50) NULL COMMENT '存放位置（字典 px_inventory_location）',
  expiry_date DATE NULL COMMENT '保质期至（日用品可不填）',
  low_stock_threshold DECIMAL(10,2) NOT NULL DEFAULT 0 COMMENT '低库存阈值，0=不预警',
  current_stock DECIMAL(10,2) NOT NULL DEFAULT 0 COMMENT '当前库存（流水冗余列，事务维护）',
  status CHAR(1) NOT NULL DEFAULT '0' COMMENT '状态（0正常 1停用）',
  remind_stage VARCHAR(8) NULL COMMENT '已触发的效期提醒级别：d90/d30/d7/expired，防重发',
  low_stock_last_time DATETIME NULL COMMENT '上次低库存提醒时间，7天内不重复提醒',
  remark VARCHAR(500) NULL COMMENT '备注',
  del_flag CHAR(1) NOT NULL DEFAULT '0' COMMENT '删除标志（0存在 2删除）',
  create_by VARCHAR(64) NULL COMMENT '创建者',
  create_time DATETIME NULL COMMENT '创建时间',
  update_by VARCHAR(64) NULL COMMENT '更新者',
  update_time DATETIME NULL COMMENT '更新时间',
  KEY idx_name (name),
  KEY idx_expiry_date (expiry_date),
  KEY idx_category_location (category, location)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin COMMENT='家庭库存-库存项';

-- ------------------------------------------------------------
-- 2. 库存流水（库存唯一事实来源，不可删除，纠错走 adjust）
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS px_inventory_flow (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  item_id BIGINT NOT NULL COMMENT '库存项ID',
  type VARCHAR(20) NOT NULL COMMENT '类型：purchase购入 use取用 dispose丢弃 adjust盘点校正',
  quantity DECIMAL(10,2) NOT NULL COMMENT '带符号变动量：购入为正，取用/丢弃为负，adjust按差值',
  source_type VARCHAR(20) NOT NULL DEFAULT 'manual' COMMENT '来源：manual手工 shopping_batch购物结算入库 ai助手',
  source_id BIGINT NULL COMMENT '来源单据ID（如购物结算批次）',
  flow_time DATETIME NOT NULL COMMENT '发生时间',
  remark VARCHAR(500) NULL COMMENT '备注',
  create_by VARCHAR(64) NULL COMMENT '创建者',
  create_time DATETIME NULL COMMENT '创建时间',
  KEY idx_item (item_id),
  KEY idx_source (source_type, source_id),
  KEY idx_flow_time (flow_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin COMMENT='家庭库存-库存流水';

-- ------------------------------------------------------------
-- 3. 字典：品类 / 存放位置
-- ------------------------------------------------------------
INSERT INTO `sys_dict_type`(`dict_name`, `dict_type`, `status`, `create_by`, `create_time`, `remark`)
SELECT '库存品类', 'px_inventory_category', '0', 'admin', NOW(), '家庭库存品类'
WHERE NOT EXISTS (SELECT 1 FROM `sys_dict_type` WHERE `dict_type` = 'px_inventory_category');
INSERT INTO `sys_dict_type`(`dict_name`, `dict_type`, `status`, `create_by`, `create_time`, `remark`)
SELECT '库存存放位置', 'px_inventory_location', '0', 'admin', NOW(), '家庭库存存放位置'
WHERE NOT EXISTS (SELECT 1 FROM `sys_dict_type` WHERE `dict_type` = 'px_inventory_location');

INSERT INTO `sys_dict_data`(`dict_sort`, `dict_label`, `dict_value`, `dict_type`, `list_class`, `is_default`, `status`, `create_by`, `create_time`)
SELECT t.s, t.l, t.v, t.t, t.cls, 'N', '0', 'admin', NOW()
FROM (
  SELECT 1 AS s, '食材' AS l, '1' AS v, 'px_inventory_category' AS t, 'success' AS cls UNION ALL
  SELECT 2, '调料', '2', 'px_inventory_category', 'warning' UNION ALL
  SELECT 3, '饮品', '3', 'px_inventory_category', 'primary' UNION ALL
  SELECT 4, '零食', '4', 'px_inventory_category', 'danger' UNION ALL
  SELECT 5, '日用品', '5', 'px_inventory_category', 'info' UNION ALL
  SELECT 9, '其他', '9', 'px_inventory_category', '' UNION ALL
  SELECT 1, '冰箱', '1', 'px_inventory_location', '' UNION ALL
  SELECT 2, '冷冻', '2', 'px_inventory_location', '' UNION ALL
  SELECT 3, '橱柜', '3', 'px_inventory_location', '' UNION ALL
  SELECT 4, '储物间', '4', 'px_inventory_location', '' UNION ALL
  SELECT 9, '其他', '9', 'px_inventory_location', ''
) t
WHERE NOT EXISTS (
  SELECT 1 FROM `sys_dict_data` d
  WHERE d.`dict_type` = t.t AND d.`dict_value` = t.v
);

-- ------------------------------------------------------------
-- 4. 系统参数（提醒渠道沿用系统既有通知配置，见 V1.9.8，不单独维护 webhook）
-- ------------------------------------------------------------
INSERT INTO `sys_config`(`config_name`, `config_key`, `config_value`, `config_type`, `create_by`, `create_time`, `remark`)
SELECT '库存效期分级提醒阈值(天)', 'sys.inventory.remind.level.days', '90,30,7', 'Y', 'admin', NOW(),
       '效期提醒分级：进入距到期N天窗口各提醒一次，逗号分隔从大到小；留空关闭效期提醒'
WHERE NOT EXISTS (SELECT 1 FROM `sys_config` WHERE `config_key` = 'sys.inventory.remind.level.days');

-- ------------------------------------------------------------
-- 5. 菜单：PC 端「家庭库存」挂「生活助手」目录 + 按钮权限 + App 入口
-- ------------------------------------------------------------
INSERT INTO `sys_menu`(`menu_name`, `parent_id`, `order_num`, `path`, `component`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `remark`, `is_app`, `app_path`)
SELECT '家庭库存',
       (SELECT menu_id FROM `sys_menu` WHERE `menu_name` = '生活助手' AND `menu_type` = 'M' LIMIT 1),
       12,
       'inventory',
       'px/life/inventory/index',
       1, 0, 'C', '0', '0', 'px:life:inventory:list', 'shopping', 'admin', NOW(),
       '家庭食材与日用品库存、保质期管理', '1', '/pages_life/inventory/index'
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'px:life:inventory:list');

INSERT INTO `sys_menu`(`menu_name`, `parent_id`, `order_num`, `path`, `component`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `remark`)
SELECT '库存查询', (SELECT menu_id FROM `sys_menu` WHERE `perms` = 'px:life:inventory:list' LIMIT 1), 1, '', NULL, 1, 0, 'F', '0', '0', 'px:life:inventory:query', '#', 'admin', NOW(), ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'px:life:inventory:query');
INSERT INTO `sys_menu`(`menu_name`, `parent_id`, `order_num`, `path`, `component`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `remark`)
SELECT '库存新增', (SELECT menu_id FROM `sys_menu` WHERE `perms` = 'px:life:inventory:list' LIMIT 1), 2, '', NULL, 1, 0, 'F', '0', '0', 'px:life:inventory:add', '#', 'admin', NOW(), ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'px:life:inventory:add');
INSERT INTO `sys_menu`(`menu_name`, `parent_id`, `order_num`, `path`, `component`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `remark`)
SELECT '库存修改', (SELECT menu_id FROM `sys_menu` WHERE `perms` = 'px:life:inventory:list' LIMIT 1), 3, '', NULL, 1, 0, 'F', '0', '0', 'px:life:inventory:edit', '#', 'admin', NOW(), ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'px:life:inventory:edit');
INSERT INTO `sys_menu`(`menu_name`, `parent_id`, `order_num`, `path`, `component`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `remark`)
SELECT '库存删除', (SELECT menu_id FROM `sys_menu` WHERE `perms` = 'px:life:inventory:list' LIMIT 1), 4, '', NULL, 1, 0, 'F', '0', '0', 'px:life:inventory:remove', '#', 'admin', NOW(), ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'px:life:inventory:remove');

-- ------------------------------------------------------------
-- 6. 定时任务：效期+低库存每日扫描（默认暂停，配置好提醒渠道后启用）
-- ------------------------------------------------------------
INSERT INTO `sys_job`(`job_name`, `job_group`, `invoke_target`, `cron_expression`, `misfire_policy`, `concurrent`, `status`, `create_by`, `create_time`, `remark`)
SELECT '家庭库存效期提醒', 'DEFAULT', 'inventoryExpiryTask.scan', '0 0 8 * * ?', '3', '1', '1', 'admin', NOW(),
       '每日08:00扫描库存效期分级(d90/d30/d7/expired)与低库存，邮件+站内通知；默认暂停，配置提醒渠道后在定时任务管理中启用'
WHERE NOT EXISTS (SELECT 1 FROM `sys_job` WHERE `invoke_target` = 'inventoryExpiryTask.scan');
