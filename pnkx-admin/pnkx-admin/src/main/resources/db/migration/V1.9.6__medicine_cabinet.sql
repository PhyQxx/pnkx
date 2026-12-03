-- ============================================================
-- V1.9.6 家庭药箱（药品库存管理）
--   三张业务表：px_medicine 药品档案 / px_medicine_flow 库存流水 / px_medicine_catalog 药品目录(NMPA)
--   库存由流水驱动：档案上的 current_stock 是事务内同步维护的冗余列，仅用于查询加速。
--   附带：分类/位置字典、提醒相关系统参数、PC+App 菜单、效期提醒定时任务(默认暂停)。
--   风格：CREATE TABLE IF NOT EXISTS + INSERT ... WHERE NOT EXISTS 幂等，可重复执行。
-- ============================================================

-- ------------------------------------------------------------
-- 1. 药品档案
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS px_medicine (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  name VARCHAR(100) NOT NULL COMMENT '药品名称',
  barcode VARCHAR(32) NULL COMMENT '条码（扫药盒/手动录入）',
  approval_no VARCHAR(64) NULL COMMENT '批准文号',
  spec VARCHAR(100) NULL COMMENT '规格',
  dosage_form VARCHAR(50) NULL COMMENT '剂型',
  category VARCHAR(50) NULL COMMENT '分类（字典 px_medicine_category）',
  location VARCHAR(50) NULL COMMENT '存放位置（字典 px_medicine_location）',
  owner_user_id BIGINT NULL COMMENT '归属成员用户ID（可空=全家共用）',
  unit VARCHAR(20) NULL COMMENT '单位（盒/瓶/板/支）',
  production_date DATE NULL COMMENT '生产日期',
  expiry_date DATE NOT NULL COMMENT '效期至',
  current_stock INT NOT NULL DEFAULT 0 COMMENT '当前库存（流水冗余列）',
  low_stock_threshold INT NOT NULL DEFAULT 0 COMMENT '低库存阈值，0=不预警',
  images VARCHAR(1000) NULL COMMENT '照片URL，逗号分隔',
  status CHAR(1) NOT NULL DEFAULT '0' COMMENT '状态（0正常 1停用）',
  remind_stage VARCHAR(8) NULL COMMENT '已触发的效期提醒级别：d90/d30/d7/expired，防重发',
  low_stock_last_time DATETIME NULL COMMENT '上次低库存提醒时间，7天内不重复提醒',
  remark VARCHAR(500) NULL COMMENT '备注',
  del_flag CHAR(1) NOT NULL DEFAULT '0' COMMENT '删除标志（0存在 2删除）',
  create_by VARCHAR(64) NULL COMMENT '创建者',
  create_time DATETIME NULL COMMENT '创建时间',
  update_by VARCHAR(64) NULL COMMENT '更新者',
  update_time DATETIME NULL COMMENT '更新时间',
  UNIQUE KEY uk_barcode (barcode),
  KEY idx_expiry_date (expiry_date),
  KEY idx_category_location (category, location)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin COMMENT='家庭药箱-药品档案';

-- ------------------------------------------------------------
-- 2. 库存流水（库存唯一事实来源，不可删除，纠错走 adjust）
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS px_medicine_flow (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  medicine_id BIGINT NOT NULL COMMENT '药品档案ID',
  type VARCHAR(20) NOT NULL COMMENT '类型：purchase购入 use取用 dispose报废 adjust盘点校正',
  quantity INT NOT NULL COMMENT '带符号变动量：购入为正，取用/报废为负，adjust按差值',
  flow_user_id BIGINT NULL COMMENT '取用/操作关联成员用户ID',
  flow_time DATETIME NOT NULL COMMENT '发生时间',
  remark VARCHAR(500) NULL COMMENT '备注',
  create_by VARCHAR(64) NULL COMMENT '创建者',
  create_time DATETIME NULL COMMENT '创建时间',
  KEY idx_medicine (medicine_id),
  KEY idx_flow_time (flow_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin COMMENT='家庭药箱-库存流水';

-- ------------------------------------------------------------
-- 3. 药品目录（NMPA 本地数据 + 在线API兜底命中缓存，扫码自动填充来源）
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS px_medicine_catalog (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  barcode VARCHAR(32) NOT NULL COMMENT '条码',
  name VARCHAR(200) NOT NULL COMMENT '药品名称',
  spec VARCHAR(100) NULL COMMENT '规格',
  dosage_form VARCHAR(50) NULL COMMENT '剂型',
  manufacturer VARCHAR(200) NULL COMMENT '生产厂家',
  approval_no VARCHAR(64) NULL COMMENT '批准文号',
  source VARCHAR(20) NOT NULL DEFAULT 'nmpa' COMMENT '来源：nmpa本地导入 / api在线查询',
  create_time DATETIME NULL COMMENT '导入时间',
  UNIQUE KEY uk_barcode (barcode)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin COMMENT='家庭药箱-药品目录(NMPA)';

-- ------------------------------------------------------------
-- 4. 字典：药品分类 / 存放位置
-- ------------------------------------------------------------
INSERT INTO `sys_dict_type`(`dict_name`, `dict_type`, `status`, `create_by`, `create_time`, `remark`)
SELECT '药品分类', 'px_medicine_category', '0', 'admin', NOW(), '家庭药箱药品分类'
WHERE NOT EXISTS (SELECT 1 FROM `sys_dict_type` WHERE `dict_type` = 'px_medicine_category');
INSERT INTO `sys_dict_type`(`dict_name`, `dict_type`, `status`, `create_by`, `create_time`, `remark`)
SELECT '药品存放位置', 'px_medicine_location', '0', 'admin', NOW(), '家庭药箱存放位置'
WHERE NOT EXISTS (SELECT 1 FROM `sys_dict_type` WHERE `dict_type` = 'px_medicine_location');

INSERT INTO `sys_dict_data`(`dict_sort`, `dict_label`, `dict_value`, `dict_type`, `list_class`, `is_default`, `status`, `create_by`, `create_time`)
SELECT t.s, t.l, t.v, t.t, t.cls, 'N', '0', 'admin', NOW()
FROM (
  SELECT 1 AS s, '内服药品' AS l, '1' AS v, 'px_medicine_category' AS t, 'primary' AS cls UNION ALL
  SELECT 2, '外用药品', '2', 'px_medicine_category', 'success' UNION ALL
  SELECT 3, '儿童用药', '3', 'px_medicine_category', 'warning' UNION ALL
  SELECT 4, '急救用品', '4', 'px_medicine_category', 'danger' UNION ALL
  SELECT 5, '医疗器械', '5', 'px_medicine_category', 'info' UNION ALL
  SELECT 6, '其他', '6', 'px_medicine_category', '' UNION ALL
  SELECT 1, '客厅药箱', '1', 'px_medicine_location', '' UNION ALL
  SELECT 2, '卧室抽屉', '2', 'px_medicine_location', '' UNION ALL
  SELECT 3, '冰箱', '3', 'px_medicine_location', '' UNION ALL
  SELECT 9, '其他', '9', 'px_medicine_location', ''
) t
WHERE NOT EXISTS (
  SELECT 1 FROM `sys_dict_data` d
  WHERE d.`dict_type` = t.t AND d.`dict_value` = t.v
);

-- ------------------------------------------------------------
-- 5. 系统参数
-- ------------------------------------------------------------
INSERT INTO `sys_config`(`config_name`, `config_key`, `config_value`, `config_type`, `create_by`, `create_time`, `remark`)
SELECT '药箱效期分级提醒阈值(天)', 'sys.medicine.remind.level.days', '90,30,7', 'Y', 'admin', NOW(),
       '效期提醒分级：进入距到期N天窗口各提醒一次，逗号分隔从大到小；留空关闭效期提醒'
WHERE NOT EXISTS (SELECT 1 FROM `sys_config` WHERE `config_key` = 'sys.medicine.remind.level.days');
INSERT INTO `sys_config`(`config_name`, `config_key`, `config_value`, `config_type`, `create_by`, `create_time`, `remark`)
SELECT '药箱提醒webhook地址', 'sys.medicine.webhook.url', '', 'Y', 'admin', NOW(),
       '效期/低库存提醒的webhook地址，自动识别飞书/钉钉/通用格式，留空不发'
WHERE NOT EXISTS (SELECT 1 FROM `sys_config` WHERE `config_key` = 'sys.medicine.webhook.url');
INSERT INTO `sys_config`(`config_name`, `config_key`, `config_value`, `config_type`, `create_by`, `create_time`, `remark`)
SELECT '药箱提醒邮件收件人', 'sys.medicine.notify.emails', '', 'Y', 'admin', NOW(),
       '效期/低库存提醒邮件收件人，逗号分隔；留空则按可见群组成员的用户邮箱发送'
WHERE NOT EXISTS (SELECT 1 FROM `sys_config` WHERE `config_key` = 'sys.medicine.notify.emails');
INSERT INTO `sys_config`(`config_name`, `config_key`, `config_value`, `config_type`, `create_by`, `create_time`, `remark`)
SELECT '药箱条码在线查询接口', 'sys.medicine.lookup.api', '', 'Y', 'admin', NOW(),
       'NMPA本地目录未命中时的在线条码查询URL模板，{barcode}为条码占位符，返回JSON需含 name 字段（可带 spec/manufacturer/approval_no）；留空则跳过在线兜底'
WHERE NOT EXISTS (SELECT 1 FROM `sys_config` WHERE `config_key` = 'sys.medicine.lookup.api');

-- ------------------------------------------------------------
-- 6. 菜单：PC 端「家庭药箱」挂「生活助手」目录 + 按钮权限 + App 入口
-- ------------------------------------------------------------
INSERT INTO `sys_menu`(`menu_name`, `parent_id`, `order_num`, `path`, `component`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `remark`, `is_app`, `app_path`)
SELECT '家庭药箱',
       (SELECT menu_id FROM `sys_menu` WHERE `menu_name` = '生活助手' AND `menu_type` = 'M' LIMIT 1),
       11,
       'medicine',
       'px/life/medicine/index',
       1, 0, 'C', '0', '0', 'px:medicine:list', 'first-aid-kit', 'admin', NOW(),
       '家庭药品库存与效期管理', '1', '/pages_life/medicine/index'
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'px:medicine:list');

INSERT INTO `sys_menu`(`menu_name`, `parent_id`, `order_num`, `path`, `component`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `remark`)
SELECT '药箱查询', (SELECT menu_id FROM `sys_menu` WHERE `perms` = 'px:medicine:list' LIMIT 1), 1, '', NULL, 1, 0, 'F', '0', '0', 'px:medicine:query', '#', 'admin', NOW(), ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'px:medicine:query');
INSERT INTO `sys_menu`(`menu_name`, `parent_id`, `order_num`, `path`, `component`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `remark`)
SELECT '药箱新增', (SELECT menu_id FROM `sys_menu` WHERE `perms` = 'px:medicine:list' LIMIT 1), 2, '', NULL, 1, 0, 'F', '0', '0', 'px:medicine:add', '#', 'admin', NOW(), ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'px:medicine:add');
INSERT INTO `sys_menu`(`menu_name`, `parent_id`, `order_num`, `path`, `component`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `remark`)
SELECT '药箱修改', (SELECT menu_id FROM `sys_menu` WHERE `perms` = 'px:medicine:list' LIMIT 1), 3, '', NULL, 1, 0, 'F', '0', '0', 'px:medicine:edit', '#', 'admin', NOW(), ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'px:medicine:edit');
INSERT INTO `sys_menu`(`menu_name`, `parent_id`, `order_num`, `path`, `component`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `remark`)
SELECT '药箱删除', (SELECT menu_id FROM `sys_menu` WHERE `perms` = 'px:medicine:list' LIMIT 1), 4, '', NULL, 1, 0, 'F', '0', '0', 'px:medicine:remove', '#', 'admin', NOW(), ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'px:medicine:remove');

-- ------------------------------------------------------------
-- 7. 定时任务：效期+低库存每日扫描（默认暂停，配置好提醒渠道后启用）
-- ------------------------------------------------------------
INSERT INTO `sys_job`(`job_name`, `job_group`, `invoke_target`, `cron_expression`, `misfire_policy`, `concurrent`, `status`, `create_by`, `create_time`, `remark`)
SELECT '家庭药箱效期提醒', 'DEFAULT', 'medicineExpiryTask.scan', '0 0 8 * * ?', '3', '1', '1', 'admin', NOW(),
       '每日08:00扫描药品效期分级(d90/d30/d7/expired)与低库存，邮件+webhook+站内通知；默认暂停，配置提醒渠道后在定时任务管理中启用'
WHERE NOT EXISTS (SELECT 1 FROM `sys_job` WHERE `invoke_target` = 'medicineExpiryTask.scan');
