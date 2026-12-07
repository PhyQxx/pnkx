# pnkx-ui 主题推广 Batch 1 开发自测报告

## 1. 分支、工作区与基线核验

| 项目 | 值 |
| --- | --- |
| 分支名称 | `PhyQxx/pnkx-ui-theme-rollout-batch1` |
| 工作区路径 | `/Users/peihaoyu/orca/workspaces/code/pnkx-ui-theme-rollout-batch1` |
| `main` 基线提交 | `2a22669d0a767ba6f433e54119bd4bd5a273bceb`（`git merge-base --is-ancestor main HEAD` 通过） |
| 交互修复基线提交 | `5857ffc45cc532962378954c665bd2e5136e11e3`（`PhyQxx/pnkx-ui-interaction-fixes`，祖先校验通过） |
| 仪表盘锚点基线提交 | `6ca64b1a7bcfb3bcf89a69f1f0dc79656a3635f5`（`PhyQxx/pnkx-ui-dashboard-anchor`，祖先校验通过） |
| Batch 1 代码实现提交 SHA | `ec599c724b9ca06facd1acc897ef534b79387319` |
| 远端推送/合并状态 | 仅本地提交；未执行 `git push`、未合入 `main`、未修改任何原有分支 |

## 2. Batch 1 核心交付范围

### A. 全局方向 C 设计令牌基座与双端承接
- `pnkx-ui/src/assets/styles/design-tokens.scss`：全量切换至方向 C 亮/暗令牌（`--pnkx-bg` 亮 `#f5f8fc` / 暗 `#0d1420`，主蓝 `#2563eb` / 暗 `#7db5ff`，收入＋ `#166534` / 暗 `#62d49a`，支出− `#b91c1c` / 暗 `#ff8f96`，警示 `#92400e` / 暗 `#f2bf70`，中性 `#526176` / 暗 `#a8b5c7`），统一映射 Element Plus `--el-*` 与历史 `--bg-*`/`--text-*`/`--border-*`/`--color-*` 别名，补充移动端引用别名 `--pnkx-text-primary` / `--pnkx-bg-secondary`，并预置 Batch 3 章节阅读器护眼底色令牌（亮 `#f7f4ec` / `#fffdf8`，暗 `#111824` / `#17202e` / 正文 `#dce5f2`）。
- `pnkx-ui/src/assets/styles/index.scss`、`modern-overrides.scss`、`pnkx.scss`：清除暗色模式下的硬编码亮底/浅色文字残留，修复 Element Plus 2.7 默认尺寸主按钮样式被 `.el-button--default` 覆盖问题，新增 P1–P4 复用基类（`.pnkx-page-head`、`.pnkx-state-panel`、`.pnkx-badge`、`.pnkx-row-actions`、768 `.optional` 列自动隐藏）。
- `pnkx-ui/src/layout/index.vue`：将非工作台页的 `.quick-action-dock` 调整至右下角停靠，避免在 1440/768 列表页中遮挡表格最右侧操作列（工作台顶栏入口保持原位不变）。
- `pnkx-ui/src/mobile/styles/mobile.scss`、`src/mobile/views/mine/setting.vue`：全量映射 `--van-*` 变量至方向 C `--pnkx-*`，68 个 `/m/*` 页面自动继承亮/暗主题；落地 Decision 1 768px 强制移动模式（`@media (min-width: 600px)`）`680px` 居中最大宽容器与重点卡片流双列/六列网格（`/m/home` 双列 Bento、`/m/function` 六列宫格、`/m/medicine` 双列药卡、`/m/todo` 双列待办）；修复移动设置页深色开关 `dispatch('app/toggleTheme')` 命名空间。
- `pnkx-ui/src/views/homepage/workbench/workbench.scss`：将 `--wb-*` 变量直接绑定至全局 `--pnkx-*`，保持仪表盘锚点页与全局基座同源无回归。

### B. 通用双端中性入口页（1440 / 768 / 390 + 亮暗适配）
- `/login`（`src/views/login.vue`）：保持在 `NEUTRAL_PATHS` 不自动分流，390px 移动端 16px 边距卡片布局、输入框与主按钮热区 ≥ 44px，补齐登录失败内联错误提示并保留输入。
- `/401`（`src/views/error/401.vue`）与 `/404`（`src/views/error/404.vue`）：统一方向 C 边框卡片与高对比语义色，1440/768/390 响应式布局与按钮热区达标。

### C. 11 个典型页面视图与 P1–P4 母版落地
- **文章管理（P1）** `src/views/px/blog/article/index.vue`：新增发布状态/可见性快捷筛选、语义状态徽标、768px `.optional` 次要列隐藏、行操作不折行，保留 A02 四态与筛选恢复。
- **文章编辑器** `src/views/px/blog/article/edit/index.vue`：1440 双栏（左标题正文 / 右发布设置），768 纵排；补齐文章读取失败/403 反馈；完整保留 A01 发布失败不卸载编辑器、修改留存与重置二次确认。
- **留言管理（P3）** `src/views/px/blog/message/index.vue`：严格保持**仅查阅与删除（删除前二次确认），无驳回按钮、无驳回逻辑、无作者通知**；新增来源信息展开行、操作列右侧固定与失败重试条，补齐四态。
- **生活账本总览与分类统计（P4）** `src/views/px/life/bookkeeping/statistics.vue`、`BudgetPanel.vue`、`src/views/dashboard/LineChart.vue`、`PieChart.vue`：KPI 卡 12px 圆角与等宽数字、收支/净收支语义色对齐 A05/item 26、分类占比明细表、ECharts 暗色坐标轴/图例/提示框适配与预算面板暗色修复，补齐加载/空/失败/权限四态。
- **待办列表 / 详情（P2）** `src/views/px/life/todo/index.vue`、`TodoSidebar.vue`、`TodoListPanel.vue`、`TodoDetail.vue`：1440 主从双栏、768 全宽列表进入单列详情、返回时完整恢复筛选/分页/滚动与触发行焦点；收敛彩虹渐变至方向 C 软底色，按权限控制写入口与四态反馈。
- **日记列表 / 详情（P2）** `src/views/px/life/diary/index.vue`、`DiarySidebar.vue`、`DiaryDetailPanel.vue`：保留日历/列表切换，1440 主从双栏、768 全宽列表进单列阅读，返回完整恢复搜索词、滚动与原卡片焦点；按权限控制编辑删除与四态反馈。
- **用户管理 / 角色管理（P1）** `src/views/system/user/index.vue`、`src/views/system/role/index.vue`：顶栏筛选折行、768 部门树折叠与 `.optional` 次要列隐藏、角色数据范围前置列、行操作不折行、四态齐全且只读角色禁改状态开关。

## 3. 自动化验证与门禁汇总

| 验证项 | 命令 | 结果 | 日志路径 |
| --- | --- | --- | --- |
| 全量单元测试 | `npm run test:unit` | **93/93 通过（0 失败）** | `/Users/peihaoyu/.gemini/antigravity-cli/brain/d0b453e5-573c-4ecb-aa1b-b16a35716e2f/scratch/batch1-evidence/logs/final-unit.log` |
| 生产构建 | `npm run build` | **通过（退出码 0）** | `/Users/peihaoyu/.gemini/antigravity-cli/brain/d0b453e5-573c-4ecb-aa1b-b16a35716e2f/scratch/batch1-evidence/logs/final-build.log` |
| ESLint 校验对比 | `npm run lint` | **无新增错误**（基线 3 errors / 303 warnings → 改后 3 errors / 296 warnings，仅余 3 项既有历史错误） | 基线：`/Users/peihaoyu/.gemini/antigravity-cli/brain/d0b453e5-573c-4ecb-aa1b-b16a35716e2f/scratch/batch1-evidence/logs/baseline-lint.log`<br>改后：`/Users/peihaoyu/.gemini/antigravity-cli/brain/d0b453e5-573c-4ecb-aa1b-b16a35716e2f/scratch/batch1-evidence/logs/final-lint.log` |
| 令牌与工作台校验 | `npm run validate:ui` | **通过（退出码 0）** | `/Users/peihaoyu/.gemini/antigravity-cli/brain/d0b453e5-573c-4ecb-aa1b-b16a35716e2f/scratch/batch1-evidence/logs/final-validate-ui.log` |
| 移动路由映射校验 | `npm run check:mobile-map` | **通过（71 路由 / 70 映射一致）** | `/Users/peihaoyu/.gemini/antigravity-cli/brain/d0b453e5-573c-4ecb-aa1b-b16a35716e2f/scratch/batch1-evidence/logs/final-mobile-map.log` |
| item 25 交互回归（A01/A02/A05） | `E2E_WEB_PORT=47133 E2E_MOCK_PORT=48069 npx playwright test tests/e2e/12-interaction-batch1.spec.mjs --project=desktop` | **8/8 全部通过（25.6s）** | `/Users/peihaoyu/.gemini/antigravity-cli/brain/d0b453e5-573c-4ecb-aa1b-b16a35716e2f/scratch/batch1-evidence/logs/final-e2e-interaction.log` |
| 仪表盘锚点回归（AC-01~AC-08） | `WORKBENCH_URL=http://127.0.0.1:47131 WORKBENCH_CASE=AC- node ../docs/ui-review/workbench-anchor/check.mjs` | **8/8 全部通过（AC-01~AC-08 零回归）** | `/Users/peihaoyu/.gemini/antigravity-cli/brain/d0b453e5-573c-4ecb-aa1b-b16a35716e2f/scratch/batch1-evidence/logs/final-workbench-anchor.log` |
| Batch 1 验收校验（AC-B1-01~03） | `BATCH1_URL=http://127.0.0.1:47131 node .../verify-batch1-acs.mjs` | **5/5 全部通过** | `/Users/peihaoyu/.gemini/antigravity-cli/brain/d0b453e5-573c-4ecb-aa1b-b16a35716e2f/scratch/batch1-evidence/logs/verify-acs.log` |

## 4. AC-B1-01 ~ AC-B1-03 逐项结论

| AC 编号 | 验收要点 | 结论 | 验证说明 |
| --- | --- | --- | --- |
| **AC-B1-01** | 亮/暗 `--pnkx-*` 令牌无硬编码残留、对比度 ≥ 4.5:1；`/m/*` 随令牌自动生效；390 无横向溢出且热区达标；768 `?force=mobile` 680px 居中与重点页双列/六列容器生效；`<768px` PC 专属页回落 `/m/home`；中性页不自动分流 | **通过** | 自动核验亮暗全量令牌（含阅读器护眼预置变量）与 6 组核心前/背景对比度均 ≥ 4.5:1；抽检 `/m/home`、`/m/function`、`/m/medicine`、`/m/todo` 390 暗色继承与零横向溢出；768 `?force=mobile` 主区宽 ≤ 680px 且 `/m/home` 2 列、`/m/function` 6 列、`/m/medicine` 2 列；`<768px` 访问 `/system/user` 正确回落 `/m/home` 并弹出「该功能请使用电脑版访问」；`/login` `/401` `/404` 保持原地渲染且零溢出。 |
| **AC-B1-02** | item 25（A01/A02/A05 + 仪表盘锚点 AC-01~AC-08）与 11 个典型页面 + `/login` `/401` `/404` 在 1440/768 下布局、收支语义色与权限入口均达标 | **通过** | `12-interaction-batch1.spec.mjs` 8/8 通过、`workbench-anchor/check.mjs` AC-01~AC-08 8/8 通过；文章/用户/角色 768 `.optional` 次要列自动隐藏且无横向溢出；待办与日记 768 单列详情返回后完整恢复搜索词、滚动与触发行焦点；账本统计 KPI 卡与 ECharts 亮/暗配色与收支语义色达标。 |
| **AC-B1-03** | 留言管理严格仅查阅与删除（无驳回按钮与作者通知），删除二次确认，加载/空/失败/权限不足四态齐全 | **通过** | 自动化检索确认页面与逻辑中 0 处驳回按钮或作者通知；删除弹出二次确认框且取消保留原行；加载、空态、网络失败（保留筛选与重试）、403 权限不足四态全部实测通过。 |

## 5. 真实「改前 vs 改后」前后对照截图清单（65 组 / 共 130 张）

持久证据根目录：`/Users/peihaoyu/.gemini/antigravity-cli/brain/d0b453e5-573c-4ecb-aa1b-b16a35716e2f/scratch/batch1-evidence/`
- 改前目录（基线 `6ca64b1`）：`/Users/peihaoyu/.gemini/antigravity-cli/brain/d0b453e5-573c-4ecb-aa1b-b16a35716e2f/scratch/batch1-evidence/before/`
- 改后目录（Batch 1 完成后）：`/Users/peihaoyu/.gemini/antigravity-cli/brain/d0b453e5-573c-4ecb-aa1b-b16a35716e2f/scratch/batch1-evidence/after/`
- 采集与校验脚本：
  - `/Users/peihaoyu/.gemini/antigravity-cli/brain/d0b453e5-573c-4ecb-aa1b-b16a35716e2f/scratch/batch1-evidence/capture-and-verify.mjs`
  - `/Users/peihaoyu/.gemini/antigravity-cli/brain/d0b453e5-573c-4ecb-aa1b-b16a35716e2f/scratch/batch1-evidence/verify-batch1-acs.mjs`

涵盖视图（每项均含同名 `before/<name>.png` 与 `after/<name>.png` 1:1 对照）：
1. **双端中性入口页（13 组）**：
   - `login-{1440-light,1440-dark,768-light,390-light,390-dark}.png`
   - `error-401-{1440-light,1440-dark,768-light,390-light}.png`
   - `error-404-{1440-light,1440-dark,768-light,390-light}.png`
2. **仪表盘锚点页与 11 个典型页面视图（32 组）**：
   - `index-{1440-light,1440-dark,768-light,768-dark}.png`
   - `article-list-{1440-light,1440-dark,768-light}.png`
   - `article-edit-{1440-light,1440-dark,768-light}.png`
   - `message-{1440-light,1440-dark,768-light}.png`
   - `bookkeeping-stats-{1440-light,1440-dark,768-light}.png`
   - `todo-{1440-light,1440-dark,768-light}.png`、`todo-detail-{1440-light,1440-dark,768-light}.png`
   - `diary-{1440-light,1440-dark,768-light}.png`、`diary-detail-768-light.png`
   - `system-user-{1440-light,1440-dark,768-light}.png`
   - `system-role-{1440-light,1440-dark,768-light}.png`
3. **移动端 `/m/*` 令牌继承与 768 `?force=mobile`（20 组）**：
   - `m-home-{390-light,390-dark,768-force-mobile-light,768-force-mobile-dark}.png`
   - `m-function-{390-light,390-dark,768-force-mobile-light,768-force-mobile-dark}.png`
   - `m-medicine-{390-light,390-dark,768-force-mobile-light,768-force-mobile-dark}.png`
   - `m-todo-{390-light,390-dark,768-force-mobile-light,768-force-mobile-dark}.png`
   - `m-bookkeeping-{390-light,390-dark,768-force-mobile-light,768-force-mobile-dark}.png`

## 6. 已知边界（供独立测试/验收阶段覆盖）

1. **模拟接口夹具与真实后端权限域差异**：本自测使用确定性 Playwright 路由拦截模拟管理员、受限/403 响应及网络异常；独立验收需接入本地真实后端核验真实多角色账号（管理员/普通/只读/混合角色）与服务端数据权限过滤。
2. **文章状态/可见性快捷筛选的后端字段兼容**：文章管理已按 item 30/35 将 `state`、`open` 前置为查询参数传给 `/admin/article/listArticleNotContent`，独立验收需在真实后端确认该接口对 `state`/`open` 查询参数的过滤行为。
3. **跨批次模块边界**：章节阅读器业务页（Batch 3，本批仅预置全局护眼令牌）、Swagger/Druid/表单构建外框（Batch 4）及生活账本其余 4 个子标签（Batch 2）未在本批越界改造。
4. **真机与安全区校验**：390×844 与 768×900 均在桌面 Chromium 模拟视口下验证，iOS Safari / Android Chrome 的 `safe-area-inset-bottom` 与软键盘弹起表现建议在独立验收或 Batch 2 移动核心验收时补做真机抽检。
