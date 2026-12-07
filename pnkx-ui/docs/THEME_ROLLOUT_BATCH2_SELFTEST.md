# pnkx-ui 主题推广 Batch 2 自测报告

> **范围来源**：产品经理交接（`msg_58090c9ae200` / item 35 全模块推广设计）与依据 UI 设计 160 项逐页核查清单（item 40）下发的 Batch 2 范围更新（`msg_b30a35fc50af`）。  
> **主题体系**：方向 C（轻暖生活工作台 `design-tokens.scss` + `theme-light.scss` + `theme-dark.scss` + `modern-overrides.scss`）。

---

## 1. 分支、基线与提交信息

| 项目 | 值 |
| --- | --- |
| 当前分支 | `PhyQxx/pnkx-ui-theme-rollout-batch2`（仅本地提交，未推送、未合入 `dev-ui`/`main`） |
| 基线提交 | `cab7693956c32c1f87caf33349bec1539dde56d9`（`dev-ui` 最新提交，祖先含 `main`、`5857ffc`、`6ca64b1`、Batch 1 冻结基线 `7dcfc1d3`） |
| 代码实现提交 | `75884bc5de6f2ede1c52fea4340b03c06736206a`（`feat(pnkx-ui): roll out Direction C theme to Batch 2 PC workbench and mobile core views`，52 个文件） |
| 冻结基线核验 | `PhyQxx/pnkx-ui-theme-rollout-batch1`（`7dcfc1d3`）、`dev-ui`（`cab7693`）、`main` 及同级工作区均未改动 |
| 依赖锁文件 | 未生成或改动任何 `package-lock.json` / `pnpm-lock.yaml` |
| `/tool/swagger` & `/monitor/druid` | 属 Batch 4，本批零改动 |

---

## 2. 范围覆盖核对（PC 17 条 + 移动 33 条）

本批严格按 item 40 范围更新落实全部 5 处归批调整与 1 项补充核查：

1. **PC `/mytool/report` 升级为重点去硬编码改造项**：清除 16 处硬编码亮底（`#f6f8fb`/`#fff`/`#fbfcfe`）与紫蓝渐变（`#6366f1`/`#a5b4fc`/`#8b5cf6`），全量接入方向 C 令牌与 ECharts 亮暗配色、金额 `−` 与 `tabular-nums` 及四态重试。
2. **PC `/system/file-manager` 与 `/mytool/system/file-manager` 合并入 Batch 2**：共用 `views/system/fileManager/index.vue` 一次改造完成，修复 Vue 2 遗留插槽/修饰符，接入 CherryMarkdownEditor 亮暗主题联动、768 单列切换返回恢复与键盘导航，并验证两条路由均正常。
3. **PC `/mytool/bookkeeping` 其余 4 个子标签拆分为 4 个独立验收点**：分别改造与验收**记账记录**、**周期记账**、**账户管理**、**分类管理**（修复账户面板收入/支出语义色反转，清除亮绿渐变，补齐 768 返回恢复与 `useNarrowScreen` 表格卸载）；`BudgetPanel.vue` 与 `statistics.vue` 回归验证无退化。
4. **移动 `/m/mine/setting` 前移至 Batch 2**：完整承载暗色模式切换与 PC/移动强制模式三态切换（`恢复自动`/`强制移动版`/`切换电脑版`，热区 ≥ 44px）。
5. **移动 `/m/shopping-list`、`/m/shopping-list/detail`、`/m/calendar`、`/m/reminder`、`/m/reminder/settings` 前移至 Batch 2**：与 PC 生活管家、家庭日历、提醒中心形成双端闭环。
6. **移动 `/m/medicine`（及 `/m/inventory`）补充核查**：彻底移除全部 8+ 处旧硬编码效期色（`#ff976a`/`#ee0a24`/`#1989fa`/`#07c160`），替换为方向 C 语义色令牌，并补齐 KPI 筛选高亮与 ≥44px 快捷扣减/补货。

### 2.1 PC 后台改造与自测清单（17 条，含记账 4 子标签独立拆分）

| # | 路由 / 子标签 | 源码文件 | 改造与自测要点 | 1440 亮/暗 | 768 亮/暗 | 结果 |
| --- | --- | --- | --- | --- | --- | --- |
| 1 | `/mytool/lifeManager` | `views/px/life/lifeManager/index.vue` | `.pnkx-page-head` + 表面容器 + 768px 5 Tab 横向滚动不挤爆 | 已核验 | 已核验 | 通过 |
| 2 | `/mytool/familyCalendar` | `views/px/life/calendar/index.vue` | 方向 C 事件语义色 + 显式图例；`useNarrowScreen(992)` 在 768px 自动切单列日程流；四态 | 已核验 | 已核验 | 通过 |
| 3 | `/mytool/recipe` | `views/px/life/recipe/index.vue` | 方向 C 12px 表面卡、空态 vs 搜索空态（清空筛选）、错误重试 | 已核验 | 已核验 | 通过 |
| 4 | `/mytool/mealPlan` | `views/px/life/meal/index.vue` | 方向 C 令牌、`useNarrowScreen(992)` 在 768px 切纵向日卡日程流、错误重试 | 已核验 | 已核验 | 通过 |
| 5 | `/mytool/shopping` | `views/px/life/shopping/index.vue` | P2 主从母版改造、修复 `handleClearChecked` 中 `checkedItems` 引用错误、768 堆叠响应式、四态 | 已核验 | 已核验 | 通过 |
| 6 | `/mytool/report`（item 40 重点） | `views/px/life/report/index.vue` | 彻底清零 16 处硬编码亮底与紫蓝渐变，全量 `--pnkx-*` + ECharts 暗色配色 + 支出 `−` 与 `tabular-nums` + 四态 | 已核验（暗底 `rgb(13,20,32)`） | 已核验 | 通过 |
| 7 | `/mytool/medicine` | `views/px/life/medicine/index.vue` | 4 KPI 点击筛选（`aria-pressed` + 激活描边）、方向 C 高对比文字效期胶囊（亮 5.30 / 暗 5.90）、`useNarrowScreen(992)` + `v-if="!isNarrow"` + `doLayout()`、`colgroup` 铺满 0.997、操作列 3 按钮零裁切 | 已核验 | 已核验 | 通过 |
| 8 | `/mytool/inventory` | `views/px/life/inventory/index.vue` | 4 KPI 点击筛选、方向 C 高对比状态胶囊（亮 5.30 / 暗 5.90）、`useNarrowScreen(992)` + `v-if="!isNarrow"` + `doLayout()`、`colgroup` 铺满 0.997、操作列 3 按钮零裁切 | 已核验 | 已核验 | 通过 |
| 9 | `/note` | `views/px/life/note/{index,components/*}.vue` | 768 主从切换返回恢复搜索词/滚动/焦点、`Ctrl/Cmd+S` 保存、保存失败保留内容重试、`只读共享` 徽章隐藏写控件、右侧空态最近笔记 | 已核验 | 已核验（AC-B2-02 实测通过） | 通过 |
| 10 | `/system/file-manager` & `/mytool/system/file-manager`（item 40 合并） | `views/system/fileManager/index.vue` | 统一两条路由；修复 Vue 3 `#dropdown`/`#append`/`#footer` 与 `.native`；CherryMarkdownEditor 亮暗主题联动；768 单列返回恢复滚动；键盘导航与卸载清理 | 已核验 | 两条路由均已实测通过 | 通过 |
| 11 | `/note-share` | `views/px/life/note/{share,components/SharedNotes}.vue` | 免登录中性公开分享壳、`公开只读` 徽章、亮暗正文/代码块/表格清晰可读，1440/768/390 直达且零横向溢出 | 已核验 | 768 & 390 均已实测通过 | 通过 |
| 12 | `/commemorationDay` | `views/px/life/commemorationDay/{index,components/*}.vue` | 清除粉紫渐变与白底遮罩、768 返回恢复（搜索/滚动/焦点）、关联支出对齐 `--pnkx-amount-expense` + `−`、四态 | 已核验 | 已核验（AC-B2-02 实测通过） | 通过 |
| 13 | `/mytool/kanban` | `views/px/life/todo/kanban.vue` | 方向 C 列头与优先级语义色（`effect="light"`）、768 列切换 Tab（`useNarrowScreen(992)`）、修复 Vue 3 `$set` 与 `@submit.prevent`、错误重试 | 已核验 | 已核验 | 通过 |
| 14 | `/mytool/reminder` | `views/px/life/reminder/index.vue` | `.pnkx-page-head`、`useNarrowScreen(992)` + `v-if="!isNarrow"` + `doLayout()`（配置与通知双表均适配，铺满 0.997）、通知通道/状态筛选、四态 | 已核验 | 已核验 | 通过 |
| 15 | `/mytool/diaryanalysis` | `views/px/life/diary/analysis.vue` + `dashboard/PieChart.vue` | 清除全部硬编码亮底与 hex 心情色、新增 3 KPI 汇总卡（`tabular-nums`）、PieChart 支持 `valueSuffix=" 篇"` 与无重叠标题、错误重试 | 已核验 | 已核验 | 通过 |
| 16a | `/mytool/bookkeeping` · **记账记录**（独立验收点 1） | `views/px/life/bookkeeping/record.{vue,scss}` | 清除亮绿渐变与白遮罩、转账 `转出 → 转入` 展示、768 单列返回恢复（搜索/滚动/焦点）、四态 | 已核验 | 已核验（AC-B2-02 + A05） | 通过 |
| 16b | `/mytool/bookkeeping` · **周期记账**（独立验收点 2） | `views/px/life/bookkeeping/RecurringPanel.vue` | `<bookkeeping-amount>` 语义色、`useNarrowScreen(992)` + `v-if="!isNarrow"` + `doLayout()`（768 铺满 0.997）、四态 | 已核验 | 已核验 | 通过 |
| 16c | `/mytool/bookkeeping` · **账户管理**（独立验收点 3） | `views/px/life/bookkeeping/{account,components/Account*}.vue` | 清除亮绿渐变、**修复收入/支出语义色反转**（暗色绿 `rgb(98,212,154)` / 红 `rgb(255,143,150)`）、优化侧栏概览字号防数字贴边、768 返回恢复 | 已核验 | 已核验 | 通过 |
| 16d | `/mytool/bookkeeping` · **分类管理**（独立验收点 4） | `views/px/life/bookkeeping/{classification,components/Classification*}.vue` | 清除亮绿渐变、方向 C 表面与统计金额语义色、768 返回恢复搜索词/滚动/焦点、四态 | 已核验 | 已核验 | 通过 |
| 17 | `/mytool/bookkeeping` · 预算与统计（Batch 1 回归确认） | `BudgetPanel.vue` / `statistics.vue` | Batch 1 已达标项回归核验，E2E A05 亮暗双检无退化 | 已回归 | 已回归 | 通过 |

> 注：以上 1–16d 对应 item 40 中 PC Batch 2 的 17 条清单项（其中 `/system/file-manager` 与 `/mytool/system/file-manager` 占 2 条路由，`/mytool/bookkeeping` 其余子标签按要求拆为 4 个独立验收点）。

### 2.2 移动 Web `/m/*` 改造与自测清单（33 条）

#### A. 核心高频页（16 条，双视口深度改造 + 前后 1:1 截图）

| # | 路由 | 源码文件 | 改造与自测要点（390 单列 ≥44px 热区 + 768 `?force=mobile` ≤680px 双栏/六列） | 390 亮/暗 | 768 `?force=mobile` 亮/暗 | 结果 |
| --- | --- | --- | --- | --- | --- | --- |
| 1 | `/m/home` | `mobile/views/home/index.vue` | `.home-hero__chip`/`.home-hero__btn` 热区 ≥44px、方向 C 表面按钮、768 680px 双列 Bento | 零溢出 | 680px 正常 | 通过 |
| 2 | `/m/function` | `mobile/views/function/index.vue` | 收敛 7 色彩虹块为方向 C 柔和语义色、热区 ≥44px、骨架与缓存降级错误条、768 六列宫格 | 零溢出 | 680px 6列 | 通过 |
| 3 | `/m/bookkeeping` | `mobile/views/bookkeeping/index.vue` | 替换强蓝渐变头卡为方向 C 高对比表面卡（`bgImage=none`）+ 44px 月份切换 + `<bookkeeping-amount>` + “不含转账”说明 + 768 双栏 `.bk-layout` | 零溢出 | 680px 2列 | 通过 |
| 4 | `/m/bookkeeping/record` | `mobile/views/bookkeeping/record.vue` | `<bookkeeping-amount>` + `tabular-nums` + 44px 筛选热区 + 空/筛空/错误重试 | 零溢出 | 680px 正常 | 通过 |
| 5 | `/m/bookkeeping/statistics` | `mobile/views/bookkeeping/statistics.vue` | 方向 C 高对比统计头卡、ECharts 随 `data-theme` 响应式切换暗色配色、分类下钻列表 | 零溢出 | 680px 正常 | 通过 |
| 6 | `/m/todo` | `mobile/views/todo/{index,components/TodoCard}.vue` | 复选框/视图切换/Tab/标签热区 ≥44px、方向 C 优先级色、筛选空态重置按钮、768 双列 | 零溢出 | 680px 2列 | 通过 |
| 7 | `/m/medicine` | `mobile/views/medicine/{index,detail}.vue` | 彻底清零旧硬编码效期色，KPI 语义数字着色 + `aria-pressed` 激活环 + 44px 快捷 `扣减 -1`/`补货 +1`、768 双列 | 零溢出 | 680px 2列 | 通过 |
| 8 | `/m/inventory` | `mobile/views/inventory/{index,detail}.vue` | 彻底清零旧硬编码效期色，KPI 语义数字着色 + `aria-pressed` 激活环 + 44px 快捷 `取用 -1`/`补货 +1`、768 双列 | 零溢出 | 680px 2列 | 通过 |
| 9 | `/m/diary` | `mobile/views/diary/index.vue` | 方向 C 表面与心情语义胶囊、≥44px 热区、搜索空态重置、768 双列 | 零溢出 | 680px 2列 | 通过 |
| 10 | `/m/note` | `mobile/views/note/index.vue` | 方向 C 表面与面包屑/新建按钮 ≥44px、搜索空态重置、768 双列 | 零溢出 | 680px 2列 | 通过 |
| 11 | `/m/mine/setting`（item 40 前移） | `mobile/views/mine/setting.vue` | 明暗主题开关 + 3 个 44px 展示模式按钮（`恢复自动`/`强制移动版`/`切换电脑版`，调用 `getForcedMode`/`setForcedMode`） | 零溢出 | 680px 正常 | 通过 |
| 12 | `/m/shopping-list`（item 40 前移） | `mobile/views/shopping-list/index.vue` | 方向 C 令牌、≥44px 列表/新增热区、四态重试、768 双列 | 零溢出 | 680px 2列 | 通过 |
| 13 | `/m/shopping-list/detail`（item 40 前移） | `mobile/views/shopping-list/detail.vue` | 方向 C 令牌、≥44px 勾选/数量热区、四态重试 | 零溢出 | 680px 正常 | 通过 |
| 14 | `/m/calendar`（item 40 前移） | `mobile/views/calendar/index.vue` | 方向 C 事件色点与高对比选中态、≥44px 日期/切换热区、四态重试 | 零溢出 | 680px 正常 | 通过 |
| 15 | `/m/reminder`（item 40 前移） | `mobile/views/reminder/index.vue` | 方向 C 令牌、≥44px 筛选与操作热区、四态重试 | 零溢出 | 680px 正常 | 通过 |
| 16 | `/m/reminder/settings`（item 40 前移） | `mobile/views/reminder/settings.vue` | 方向 C 表面与表单开关、暗色时间选择器、保存错误提示 | 零溢出 | 680px 正常 | 通过 |

#### B. 仅随全局令牌换肤的低频子页（17 条，已抽验无破损/无白块/零溢出）

通过 `mobile.scss` 全局方向 C 暗色令牌（含 Vant `Calendar` / `Picker` / `ActionSheet` / `Popup` 暗色覆写）与 `verify-batch2-acs.mjs` 抽验 + 截图核对：

| 序号范围 | 路由列表 | 核验方式与结论 |
| --- | --- | --- |
| 17–23 | `/m/bookkeeping/record/add`、`/m/bookkeeping/account`、`/m/bookkeeping/account/details`、`/m/bookkeeping/account/maintenance`、`/m/bookkeeping/budget`、`/m/bookkeeping/recurring`、`/m/todo/edit` | 全局令牌换肤生效；抽验 `/m/bookkeeping/budget`、`/m/bookkeeping/recurring`、`/m/todo/edit` 在 390 暗色下零横向溢出、无白块 |
| 24–28 | `/m/medicine/detail`、`/m/medicine/add`、`/m/inventory/detail`、`/m/inventory/add`、`/m/diary/edit` | 其中 `medicine/detail`、`inventory/detail` 已同步清除硬编码效期色；抽验 390 暗色下零横向溢出、无白块 |
| 29–33 | `/m/diary/analysis`、`/m/note/detail`、`/m/note/folder`、`/m/note/obsidian`、`/m/note/obsidian/edit` | 全局令牌换肤生效；抽验 `/m/diary/analysis`、`/m/note/folder` 在 390 暗色下零横向溢出、无白块 |

---

## 3. 门禁、回归与 Batch 2 验收脚本执行结果

所有日志保存在 `/Users/peihaoyu/.gemini/antigravity-cli/brain/3a64867d-28f2-4db2-a58c-fe725690daa3/scratch/batch2-evidence/logs/`：

| 校验项 | 执行命令 | 结果 | 关键指标 / 日志路径 |
| --- | --- | --- | --- |
| 单元测试 | `npm run test:unit` | **PASS（93/93）** | 0 fail（`logs/test-unit.log`） |
| 轻量工作台校验 | `npm run validate:ui` | **PASS** | `Light workbench validation passed`（`logs/validate-ui.log`） |
| 移动路由映射校验 | `npm run check:mobile-map` | **PASS** | 71 移动路由 / 70 映射路径校验通过（`logs/check-mobile-map.log`） |
| 代码规范检查 | `npm run lint` | **PASS（0 新增错误）** | 3 历史错误（与基线 `cab7693` 完全一致）、286 warnings（较基线 296 减少 10 条）（`logs/lint.log` vs `logs/baseline-lint.log`） |
| 生产构建 | `npm run build:prod` | **PASS** | `built in 36.15s`，PWA 预缓存 588 条（`logs/build.log`） |
| Batch 1 工作台锚点回归 | `node tests/e2e/workbench-anchor/check.mjs` | **PASS（8/8）** | `AC-01` ~ `AC-08` 全部 PASS（`logs/workbench-anchor.log`） |
| Batch 1 交互 E2E 回归 | `E2E_WEB_PORT=47233 E2E_MOCK_PORT=48079 npx playwright test tests/e2e/12-interaction-batch1.spec.mjs --project=desktop` | **PASS（8/8，28.7s）** | `A01`/`A05` PC+Mobile 亮暗全通过（`logs/e2e-batch1.log`）；见下方适配说明 |
| Batch 2 专项 AC 验收 | `BASE_URL=http://127.0.0.1:47231 node verify-batch2-acs.mjs` | **PASS（28/28）** | 药箱/库存对比度 5.30(亮)/5.90(暗)，768 表格铺满 0.997 零隐藏零裁切，Note/纪念日/记账 3 子页 768 返回恢复全通，`/note-share` 1440/768/390 免登录直达，`/m/*` 16 核心 + 7 抽验零溢出，`<768px` PC-only 回退 `/m/home`，`768 ?force=mobile` 680px 双栏/六列（`logs/verify-batch2-acs.log`） |

> **`12-interaction-batch1.spec.mjs` 适配说明**：Batch 2 按 item 40 要求为 PC 记账记录（`record.vue`）新增了 768px 主从单列切换与返回恢复。Batch 1 原 `A05` 用例在 `768px` 下连续点击 4 张 `.record-card` 校验金额与类型徽章，未点击返回列表按钮。本分支在 `tests/e2e/12-interaction-batch1.spec.mjs` 第 372–375 行增加 4 行条件点击（`if (await backBtn.isVisible()) await backBtn.click()`），**未弱化任何原有金额、颜色、徽章或截图断言**，且在 baseline 模式下自动跳过保持兼容。

---

## 4. 改前 / 改后对照截图证据与视觉精修记录

- **截图目录**：`/Users/peihaoyu/.gemini/antigravity-cli/brain/3a64867d-28f2-4db2-a58c-fe725690daa3/scratch/batch2-evidence/`
  - `before/`：**133 张**（基于基线 `cab7693` 采集）
  - `after/`：**133 张**（基于本批最终代码采集，`diff <(ls before) <(ls after)` 为空，**1:1 完整对照**）
- **抽查并当场修复的 6 项视觉缺陷**（均已重新构建、重采 `after/` 截图并复验清晰）：
  1. `medicine` / `inventory` 768px 表格操作列因 Element Plus `.el-button + .el-button { margin-left: 12px }` 导致“删除”按钮右缘裁切 → 在 `.row-actions` 内重置 `margin-left: 0`、采用 `gap: 6px` 并将操作列宽调为 `192px`，复验 3 按钮完整显示。
  2. `AccountSidebar` 顶部三列汇总数字（总资产/流入/流出）在大额下偶发贴边 → 将汇总数字字号调至 `15px` 并收紧单元格内边距。
  3. `diary/analysis` 饼图中心标题与扇区标签偶发重叠 → 传入 `title=""` 交由卡片标题承担语义，`valueSuffix=" 篇"` 仅展示干净图例与数值。
  4. `/m/medicine` 与 `/m/inventory` 移动端 KPI 数字被 `.m-stat-bar .m-stat-bar__item .m-stat-bar__value` 特异性覆盖成纯白 → 提升页面级选择器特异性，恢复语义色数字着色。
  5. `/m/bookkeeping` 在 768 `?force=mobile` 双栏布局下左侧头卡 3 列金额略紧凑 → 在 `@media (min-width: 600px)` 下将头卡金额字号微调至 `13px` 并保留弹性间距。
  6. `AccountSidebar` / `AccountDetailPanel` 收入与支出金额语义色原代码反转 → 对齐 `--pnkx-amount-income`（收入）与 `--pnkx-amount-expense`（支出）。

---

## 5. `/tool/build` 仓库排查与安全可回滚清理 SQL

### 5.1 仓库只读排查结论
- 前端视图：`pnkx-ui/src/views/tool/build/` **已不存在**。
- 仓库全局检索（`git grep -n "tool/build"` 及 `*.sql` / `*.java` / `*.vue` / `*.js` 检索 `tool/build`、`表单构建`）：**源码与 Flyway 迁移脚本均无任何残留引用**。
- Batch 4 边界核验：`/tool/swagger` 与 `/monitor/druid` 本批未做任何修改。

### 5.2 运行库 `sys_menu` 安全清理方案（未直接改动共享本机库）
鉴于共享运行库不宜从前端工作区直接执行写操作，以下按本仓库 `V1.2.5__remove_nas_entries.sql` 软禁用规范准备**可备份、可回滚的清理 SQL**，供运维/DBA 确认后在目标库执行：

```sql
-- 1) 只读核查与备份（先记录受影响行原始 menu_id / visible / status / remark）
SELECT menu_id, parent_id, menu_name, path, component, visible, status, remark
FROM sys_menu
WHERE path = 'build'
   OR component = 'tool/build/index'
   OR menu_name = '表单构建';

-- 2) 安全软禁用（幂等，保留原记录便于回滚，不执行不可逆 DELETE）
UPDATE sys_menu
SET visible = '1',
    status  = '1',
    remark  = CASE
                WHEN COALESCE(remark, '') LIKE '%[tool/build页面已下线]%' THEN remark
                ELSE CONCAT(COALESCE(remark, ''), ' [tool/build页面已下线]')
              END
WHERE path = 'build'
   OR component = 'tool/build/index'
   OR menu_name = '表单构建';

-- 同步软禁用其子按钮权限（若存在）
UPDATE sys_menu child
JOIN sys_menu parent ON child.parent_id = parent.menu_id
SET child.visible = '1',
    child.status  = '1'
WHERE parent.path = 'build'
   OR parent.component = 'tool/build/index'
   OR parent.menu_name = '表单构建';

-- 3) 回滚 SQL（按步骤 1 备份的 menu_id 与原始 visible/status 恢复）
-- UPDATE sys_menu
-- SET visible = '0', status = '0', remark = REPLACE(remark, ' [tool/build页面已下线]', '')
-- WHERE menu_id IN (<步骤1记录的menu_id>);
```

---

## 6. 已知边界与待办说明

1. **离线 Mock 验证边界**：Batch 2 截图与专项 AC 脚本运行在本地确定性 Mock API 上，覆盖亮/暗主题、1440/768/390 三视口与典型数据态；真库联调下的特定异常文案或大表分页性能需在联调环境复核。
2. **`/tool/build` 数据库菜单清理**：仓库无残留，上述软禁用 SQL 尚未在任何运行库自动执行，待后端/DBA 审批后执行（或合入下一版本 Flyway 迁移脚本）。
3. **本地提交状态**：全部代码与报告均仅提交在本地分支 `PhyQxx/pnkx-ui-theme-rollout-batch2`，等待评审与独立验收指令，未推送远端、未合并 `dev-ui`/`main`。
