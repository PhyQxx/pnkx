# 家庭药箱设计方案

> 对应需求文档：[MEDICINE_CABINET_REQUIREMENTS.md](MEDICINE_CABINET_REQUIREMENTS.md)
> 约定基线：Flyway 当前最高 V1.9.5，本次新增迁移从 **V1.9.6** 起；表名 `px_` 前缀、`id BIGINT AUTO_INCREMENT`、`ENGINE=InnoDB utf8mb4 utf8mb4_bin`；生活域控制器无权限注解、`@Log` 审计、`startPage()+getDataTable()` 分页。

## 1. 数据库迁移（V1.9.6__medicine_cabinet.sql）

### px_medicine 药品档案

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| id | BIGINT PK AUTO_INCREMENT | |
| name | varchar(100) NOT NULL | 药品名称 |
| barcode | varchar(32) | 条码，唯一索引 |
| approval_no | varchar(64) | 批准文号 |
| spec / dosage_form | varchar(100) / varchar(50) | 规格 / 剂型 |
| category | varchar(50) | 字典 `px_medicine_category` |
| location | varchar(50) | 字典 `px_medicine_location` |
| owner_user_id | BIGINT | 归属成员，可空 |
| unit | varchar(20) | 单位（盒/瓶/板） |
| production_date / expiry_date | date | 生产日期 / 效期至（NOT NULL） |
| current_stock | INT NOT NULL DEFAULT 0 | 当前库存，流水冗余列，事务维护 |
| low_stock_threshold | INT NOT NULL DEFAULT 0 | 低库存阈值，0=不预警 |
| images | varchar(1000) | 照片 URL 逗号分隔 |
| status | char(1) DEFAULT '0' | 0 正常 / 1 停用 |
| remind_stage | varchar(8) DEFAULT NULL | 已触发的效期提醒级别：d90/d30/d7/expired，防重发 |
| low_stock_last_time | datetime | 上次低库存提醒时间，7 天内不重复 |
| remark / del_flag | varchar(500) / char(1) | |
| create_by/create_time/update_by/update_time | | 常规审计字段 |

索引：`uk_barcode`、`idx_expiry_date`、`idx_category_location`。

### px_medicine_flow 库存流水

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| id | BIGINT PK | |
| medicine_id | BIGINT NOT NULL | 关联档案，索引 |
| type | varchar(20) NOT NULL | purchase 购入 / use 取用 / dispose 报废 / adjust 盘点校正 |
| quantity | INT NOT NULL | 带符号变动量：购入为正，取用/报废为负，adjust 按差值正负 |
| flow_user_id | BIGINT | 取用/操作关联成员（谁用的） |
| flow_time | datetime NOT NULL | 发生时间 |
| remark | varchar(500) | |
| create_by/create_time | | |

流水**不可删除**，纠错一律走 `adjust` 校正流水；库存数 = 流水累计（`current_stock` 为事务内同步维护的冗余列，adjust 可触发全量重算校验）。

### px_medicine_catalog 药品目录（NMPA 本地数据）

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| id | BIGINT PK | |
| barcode | varchar(32) | 条码，唯一索引 |
| name / spec / dosage_form / manufacturer / approval_no | | 自动填充来源字段 |
| source | varchar(20) | nmpa / api |
| create_time | | |

### 迁移脚本附带

- 字典幂等插入（`INSERT ... WHERE NOT EXISTS`）：
  - `px_medicine_category`：内服药品、外用药品、儿童用药、急救用品、医疗器械、其他；
  - `px_medicine_location`：客厅药箱、卧室抽屉、冰箱、其他。
- sys_config：`medicine.remind.level.days = 90,30,7`（效期分级阈值）、`medicine.webhook.url = ''`（空则不发）、`medicine.notify.emails = ''`（逗号分隔收件人）。
- sys_menu：PC 端"家庭药箱"菜单 + 按钮 perms（`life:medicine:list/add/edit/remove`），parent 取现有生活目录 id；移动端菜单不入库（router 硬编码）。
- sys_job：`medicineExpiryTask.scan`，cron `0 0 8 * * ?`，状态暂停、上线时手动启用。

## 2. 后端设计

**模块落点**：`pnkx-life` 新增 `PxMedicine / PxMedicineFlow / PxMedicineCatalog` 的 po + mapper + service；`pnkx-admin/web/controller/life/` 新增 `PxMedicineController`、`PxMedicineFlowController`。

**数据权限**：同待办模式——列表方法标 `@DataScopeSelf(module = "medicine")`（本人 + `px_data_group` 群组成员可见，管理员不限）；写操作用 `dataPermissionService.canWrite(...)`；行动中心 group scope 的 `visibility_json` 增加 `medicine` 模块开关。

**事务**：新增流水与 `current_stock` 更新同一事务；取用库存不足时拒绝并报明确错误。

### API 清单

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/admin/medicine/list` | 分页 + 筛选（keyword/barcode/category/location/ownerUserId/status/expiryFlag） |
| GET | `/admin/medicine/{id}` | 详情 |
| POST / PUT | `/admin/medicine`、`/admin/medicine` | 新增 / 修改 |
| DELETE | `/admin/medicine/{ids}` | 逻辑删除 |
| GET | `/admin/medicine/barcode/{barcode}` | 条码查已有档案（防重复录入） |
| GET | `/admin/medicine/lookup/{barcode}` | 三级降级查询：catalog → 在线 API → 空 |
| GET | `/admin/medicine/overview` | 概览统计（总数/30 天内到期/已过期/低库存） |
| GET | `/admin/medicine/expiryCalendar?month=yyyy-MM` | 日历月视图数据 |
| GET | `/admin/medicineFlow/list` | 分页，medicineId/userId/type 过滤 |
| POST | `/admin/medicineFlow` | 记流水（事务同步库存） |

### 提醒任务（medicineExpiryTask）

每日 08:00 扫描 `status='0'` 的药品：
1. 按 `expiry_date - today` 匹配级别（[0,7]→d7、(7,30]→d30、(30,90]→d90、<0→expired），级别未在 `remind_stage` 中则发送并更新；
2. `low_stock_threshold > 0` 且 `current_stock <= threshold`，距 `low_stock_last_time` 超 7 天 → 发送低库存提醒；
3. 渠道投递在 `PxMedicineRemindServiceImpl.deliver()` 内直接完成（不走统一提醒引擎的 bindReminder 白名单）：邮件（`sys.medicine.notify.emails` 配置优先，留空则按数据权限群组成员邮箱 `selectRemindEmails`，HTML 效期表格）+ 通用 webhook（`sys.medicine.webhook.url`，按 URL host 适配飞书/钉钉/通用格式）+ 站内（`px_life_notification` 插入 channel='medicine' 并经 `ReminderPushChannel` WebSocket 推送）。

### NMPA 目录导入

导入脚本：`code/scripts/import_nmpa_catalog.py`。

```bash
export NMPA_DB_HOST=127.0.0.1 NMPA_DB_PORT=3306 NMPA_DB_USER=xxx NMPA_DB_PASSWORD=xxx NMPA_DB_NAME=pnkx
python3 import_nmpa_catalog.py nmpa.csv            # 导入
python3 import_nmpa_catalog.py nmpa.csv --dry-run  # 仅统计不写库
```

CSV 列（表头别名自动识别，可任选）：条码/barcode、药品名称/名称（必填）、规格、剂型、生产厂家/厂家、批准文号。文件内按条码去重；库内走 `uk_barcode` + INSERT IGNORE，已有条目不覆盖（source='nmpa'）。数据来源为 NMPA 公示药品目录导出的 CSV，刷新时重新导出再跑一次即可。lookup 未命中条码时，若档案已填批准文号，可再按文号匹配一次。

## 3. 前端设计

**PC（pnkx-ui）**
- API：`src/api/px/life/medicine.js`（两端共用）。
- 页面：`src/views/px/life/medicine/`：`index.vue`（列表 + 搜索 + 统计卡片 + 倒计时配色）、`components/MedicineForm.vue`（表单 + 拍照上传）、`components/FlowList.vue`、`components/ExpiryCalendar.vue`（月历组件标到期日）。
- 菜单走 sys_menu 动态路由，无需改前端路由文件。

**移动 web（pnkx-ui/src/mobile）**
- 页面：`src/mobile/views/medicine/`：`index.vue`（统计卡片 + 搜索筛选 + 列表）、`detail.vue`（详情 + 流水 + 快捷记账弹层）、`add.vue`（录入 + 扫码 + 拍照 + 日期选择）。
- 路由：`src/mobile/router/index.js` 注册 `/m/medicine`、`/m/medicine/detail`、`/m/medicine/add`；`router/map.js` 补 UNIAPP_TO_M（pages_life/medicine/*）、PC_TO_M_KEYWORDS（'medicine'）、M_TO_PC_EXACT（/mytool/medicine）；`views/function/index.vue` EMOJI_FALLBACK 加 💊 兜底。功能宫格入口由 sys_menu `is_app='1'` + `app_path='/pages_life/medicine/index'` 驱动。
- API 复用 `@/api/px/life/medicine.js`，不建平行目录。
- **扫码组件 `components/BarcodeScanner.vue`（真新增）**：`BarcodeDetector` API 优先（Android Chrome / 部分桌面），不支持时降级 `html5-qrcode`（JS 解码）；依赖 HTTPS + 相机权限；扫码结果回填条码并触发 lookup。

## 4. 工作量拆分（一人全栈，人日）

| # | 项 | 类型 | 估算 |
| --- | --- | --- | --- |
| 1 | 迁移脚本（3 表 + 字典 + 配置 + 菜单 + job） | 机械 | 0.5 |
| 2 | 档案 CRUD + 数据权限接入 | 同构待办 | 1 |
| 3 | 流水事务 + 库存冗余列维护 | 小型新增 | 0.5 |
| 4 | lookup 三级降级 + 在线 API 适配 | 新增（有不确定性） | 1 |
| 5 | NMPA 导入脚本 + 抽样校验 | 一次性 | 1 |
| 6 | 提醒任务 + 三渠道投递 | 半新增 | 1.5 |
| 7 | PC 列表/表单/搜索/统计卡片 | 同构生活域页面 | 1.5 |
| 8 | 效期日历视图 | 新增 | 0.5~1 |
| 9 | 移动端列表/详情/录入 + 拍照 | 半同构 | 1.5 |
| 10 | 扫码组件（BarcodeDetector + 降级） | 真新增，兼容风险 | 1~1.5 |
| 11 | 移动端快捷记账流水入口 | 小型 | 0.5 |
| 12 | 双端联调 + 提醒实发验证 + 回归 | | 1 |

**合计 ≈ 10~12 人日**。

翻转条件：
- 在线条码 API 找不到可用免费源 → 第 4 项 −0.5（直存条码兜底）；
- 效期日历直接用现成日历组件 → 第 8 项取下限；
- iOS Safari 无 `BarcodeDetector` 必须引 `html5-qrcode` → 第 10 项取上限（已含在区间内）。
