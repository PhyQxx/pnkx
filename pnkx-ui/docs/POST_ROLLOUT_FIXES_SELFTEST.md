# pnkx-ui 合并 dev-ui 及首轮历史缺陷修复与测试基线更新自测报告

> **任务范围**：阶段一将全量 160 项收口分支 `PhyQxx/pnkx-ui-theme-rollout-batch2`（冻结 HEAD `24c579fe0534b0025faade2defb180dfa73ea511`）本地 `--no-ff` 合入 `dev-ui`；阶段二基于新 `dev-ui` 切出本地修复分支 `PhyQxx/pnkx-ui-post-rollout-fixes`，完成 item 46 确认的 4 项历史 P2 产品缺陷、item 45 登记的 2 项 UI 精修、全量测试基线与 17 份移动端视觉快照重建、硬编码残留收口（含协调者补充的 `/m/home` 设计口径）、过程验证脚本归档，以及后端登录验证码机制的只读排查。  
> **主题体系**：沿用方向 C（轻暖生活工作台 `design-tokens.scss` + `theme-light.scss` + `theme-dark.scss` + `modern-overrides.scss`）。

---

## 1. 阶段一：本地合并 `dev-ui` 与门禁复核

| 项目 | 值 |
| --- | --- |
| 源分支与冻结 HEAD | `PhyQxx/pnkx-ui-theme-rollout-batch2`（`24c579fe0534b0025faade2defb180dfa73ea511`，保持冻结未移动） |
| 合并目标与方式 | 本地 `dev-ui`（原 `cab7693956c32c1f87caf33349bec1539dde56d9`），`git merge --no-ff` |
| **`dev-ui` 合并提交 SHA** | `79711b2e1be29e9efd332d3da3a1765366b1f110` |
| `npm run test:unit` | **PASS（93/93，0 fail）** |
| `npm run build` | **PASS（退出码 0，PWA 预缓存 590 条）** |
| `npm run validate:ui` | **PASS（`Light workbench validation passed`）** |
| `npm run check:mobile-map` | **PASS（71 个移动路由、70 个映射路径校验通过）** |

---

## 2. 阶段二：修复分支与提交信息

| 项目 | 值 |
| --- | --- |
| 修复分支名 | `PhyQxx/pnkx-ui-post-rollout-fixes`（基于 `dev-ui` `79711b2e1be29e9efd332d3da3a1765366b1f110`，仅本地未推送） |
| **代码实现提交 SHA** | `fe9ec246bfe883eeb08705f5dc05d429fa3c913a`（48 个文件：代码、测试、脚本与 17 份视觉快照） |
| 冻结分支与红线核验 | `main`（`af6681ce`）、`PhyQxx/pnkx-ui-theme-rollout-batch1`（`7dcfc1d3`）、`PhyQxx/pnkx-ui-theme-rollout-batch2`（`24c579fe`）均未改动；`pnkx-admin` 后端零改动；未改动任何 lockfile；未推送远端、未写数据库 |

---

## 3. 修复清单逐项落地记录

### 3.1 独立验收确认的 4 项历史 P2 产品缺陷（item 46）

1. **桌面访问 `/m/todo` 落 404**：
   - **根因**：两重原因叠加——① 生产菜单注册 `/mytool/todo`，而 E2E mock 夹具与历史菜单注册 `/px/life/todo`；② `src/permission.js:45` 使用 `router.resolve(target).matched.length` 判空，因动态路由末位存在 `/:pathMatch(.*)* -> /404` 兜底路由，未注册路径仍返回 `matched.length === 1`，直接落入 `/404`。
   - **修复**：在 `src/mobile/router/map.js` 新增 `M_TO_PC_VIEW` 与 `resolveRegisteredPcTarget(mPath, router)`，优先命中真实注册路由（排除 `:pathMatch` 兜底与 `/404`），未命中时按 `meta.viewPath` 在动态菜单路由中反查（同时兼容 `/mytool/*` 与 `/px/life/*` 两代前缀），无权限时安全回落 `/index`；`src/permission.js` 改调 `resolveRegisteredPcTarget`，并在 `tests/unit/route-map.test.mjs` 补充单测断言。
   - **验证**：`check:mobile-map` PASS、`test:unit` 93/93、e2e `D4`（桌面访问 `/m/todo -> /px/life/todo`）PASS。

2. **移动全局搜索日期筛选运行时崩溃**：
   - **根因**：`src/mobile/views/search/index.vue` 中 `rangeColumns` 向 Vant 4 `van-picker` 传入纯字符串数组 `['全部时间', ...]`，触发 `TypeError: Cannot use 'in' operator to search for 'children' in 全部时间`。
   - **修复**：`rangeColumns` 改为 Vant 4 规范对象数组 `{ text, value }`，同步加固 `onRangeConfirm` 兼容 `selectedIndexes` / `selectedValues` / `selectedOptions`。
   - **验证**：e2e `R8`/`R9` PASS，390px 亮暗点击「全部时间」正常弹出选择器且零报错。

3. **家庭药箱添加页图片预览崩溃 + 历史 3 个 ESLint Error 清零**：
   - **修复**：
     - `src/mobile/views/medicine/add.vue` 补齐 `import { showImagePreview } from 'vant'` 与 `import 'vant/es/image-preview/style'`（与 `detail.vue` 一致）；
     - 顺带清除其余 2 个明确低风险历史 ESLint error：`src/mobile/components/BarcodeScanner.vue:100` 空 `catch` 块补充注释消除 `no-empty`；`src/views/homepage/components/ShoppingSummary.vue:17` 替换全角空格 `\u3000` 为普通空格消除 `no-irregular-whitespace`。
   - **验证**：ESLint error 由基线 **3 → 0**（warnings 保持 218 不升高）；`/m/medicine/add?id=1` 实测点击照片缩略图成功拉起 `.van-image-preview` 且零异常。

4. **`/system/log/ailog` 折线图图例回落「收入 / 支出」**：
   - **修复**：`src/views/dashboard/LineChart.vue` 将 `legend` 改为 `computed`，显式支持 `dataType === 'ai'` 返回 `['每日调用次数']`，仅在双序列场景渲染第二条线，AI 单序列折线附带方向 C 主色柔和面积填充；博客（`blog`）与账本（`flow`）既有双线图零回归。
   - **验证**：1440/768 亮暗截图目检确认图例为「每日调用次数」、曲线与面积清晰适配方向 C。

### 3.2 UI 终审登记的 2 项非阻断 P2 体验精修（item 45）

5. **PC `/px/ai/chat` 亮色开关文字对比度与侧栏按钮间距**：
   - **修复**：
     - `src/assets/styles/modern-overrides.scss`：同时覆盖 Element Plus 2.7.3 实际渲染的 `.el-switch__inner-wrapper` 与 `.el-switch__inner .is-text`，未开启态文字使用 `var(--pnkx-text-secondary)` + 轨道底色 `var(--pnkx-bg-soft)` + 滑块投影，开启态文字使用 `var(--pnkx-text-inverse)`；
     - `src/views/px/ai/chat/index.vue`：`.sidebar-header` 改为 `flex-direction: column; gap: 8px;`，归零 `.el-button + .el-button` 的 12px 额外左边距。
   - **验证**：1440/768 亮暗实测未开启态文字计算色亮色 `rgb(82, 97, 118)` / 暗色 `rgb(168, 181, 199)`，侧栏两按钮 `marginLeft: 0px`、`left: 216px` 像素对齐。

6. **PC `/myapp/webArticle` 二级统计抽屉图表色值**：
   - **修复**：`src/views/px/app/webArticle/index.vue` 移除 `renderStatsCharts()` 中硬编码 `#409EFF`，动态读取方向 C CSS 变量令牌（`--pnkx-primary` / `success` / `warning` / `danger` / `info` / `text` / `text-secondary` / `border` / `surface`）配置折线趋势图与分类环形图，并监听 `store.getters.theme` 在明暗切换时自动重绘。
   - **验证**：1440/768 亮暗打开「收藏统计」抽屉，双 ECharts 画布渲染清晰无硬编码。

### 3.3 全量 E2E 排查顺带根治的 3 项隐蔽运行期缺陷

在对齐 E2E 基线过程中，定位并顺带根治了 3 处真实运行期缺陷：
- **`src/store/getters.js` 缺失 `theme` getter**：导致 `XMarkDown/index.vue`、`mobile/views/book/reader.vue` 与 `webArticle/index.vue` 访问 `store.getters.theme` 时恒为 `undefined` → 补充 `theme: state => state.app.theme`。
- **`src/mobile/views/book/reader.vue:265` 切换暗色崩溃**：原代码调用不存在的 `this.$store.dispatch('settings/setTheme', mode).catch(...)` 抛出 `TypeError` → 改为 `this.$store.commit('app/SET_THEME', mode)`。
- **`src/mobile/views/automation/index.vue:181` Vant 4 时间选择器崩溃**：原 `<van-date-picker :columns-type="['year','month','day','hour','minute']">` 触发 `Error: [Vant] DatePicker: unsupported columns type: hour` → 改为 Vant 4 标准 `<van-picker-group>` 组合 `<van-date-picker>` 与 `<van-time-picker>`。

### 3.4 测试基线债务清理、并发加固与硬编码残留收口（item 46 P3）

7. **陈旧 E2E 断言与夹具对齐**：
   - `03-bookkeeping.spec.mjs`（B1）：更新月度支出汇总断言为 `−¥140.50`；
   - `11-inventory-gift.spec.mjs`（P7/P8）：更新临期标记为 `.status-pill`（含 `剩10天`）、无保质期标记为 `.status-pill--neutral`（`长期有效`），礼物操作按钮更新为「筹备」并消除「新增礼物想法」双按钮 strict mode 歧义；
   - `05-note-book.spec.mjs`（N8）：对齐护眼双模式 `.reader-setting__mode`（亮色暖纸 / 暗夜深蓝灰）及 `App-Theme` + `book_reader_setting` 持久化；
   - `02-home.spec.mjs`（H1）：对齐问候语 + 昵称（`^(夜深了|早上好|中午好|下午好|晚上好)，测试用户$`）；
   - `01-auth.spec.mjs`（A3）：定位 `.login-error-alert` 消除 Batch 1 新增内联错误条与全局通知并存的 strict mode 冲突；
   - `tests/mock-server/fixtures/ai-life.json`（R1/M8 核实）：核实二者非业务功能缺陷，系历史提交 `099fc616` 移除订阅模块时直接删掉了已读通知（`id: 3`）和第 3 个自动化模板而未同步补齐替代夹具（后端 `PxAutomationServiceImpl.templates()` 实际返回 4 个模板）→ 补齐非订阅 `sourceType: "recurring"` 已读通知与后端一致的第 3 个模板 `reading_plan`（阅读计划），并更新 M8 定时规则保存前选取「首次运行」时间。

8. **R7 与全量并发稳定性根治**：
   - **根因定位**：分析 Playwright 失败 trace 发现 `vite.config.js` 的 `optimizeDeps.include` 未包含 `VantResolver` 按需注入的 `vant/es` 及 `vant/es/<component>/style/index` 子路径。2 个并发 worker 首次访问新移动页时，Vite 5 触发运行期依赖重优化并向所有浏览器页面广播 `full-reload`，导致并发用例（A2/H3/T2/T8/R7）偶发导航中断或弹窗超时。
   - **修复**：在 `pnkx-ui/vite.config.js` `optimizeDeps.include` 补齐 `vant/es`、`html5-qrcode` 与全量 41 个 Vant 子样式入口，彻底消除运行期重优化整页刷新；同步在 `08-reminder-calendar-report-search.spec.mjs` R7 中以并发安全方式监听 `action-preview` / `accept` 请求并显式等待 `.van-dialog` 可见。
   - **验证**：全量 Playwright E2E（144 项）连续两次零失败通过；R7 专项 `--repeat-each=3 --workers=2` 3/3 全过（6.9s）。

9. **17 份移动端视觉快照重建与逐张目检**：
   - 使用 `--update-snapshots=changed` 精准重建发生变化的 17 份移动端方向 C 视觉快照（13 份亮色 + 4 份暗色，其余 22 份未变），通过 `read_file` 逐张目检全部 17 张 PNG，确认亮暗底色、文字对比度、图标与布局均无破损。

10. **硬编码残留收口（含 `/m/home` 补充口径）**：
    - `src/views/px/life/shopping/index.vue`：清除 `#fff` 及所有遗留 hex fallback，将不存在的 `--pnkx-text-placeholder` 统一替换为 `--pnkx-text-muted`，状态圆点切至 `--pnkx-*`；
    - `src/mobile/views/home/index.vue`（严格按 UI 确认补充口径）：保持亮色 `glacier-aurora-bg.jpg` 渐隐至 `var(--pnkx-bg)` 与暗色由 `mobile.scss:545-549` 屏蔽为纯 `var(--pnkx-bg)` 的头图策略不变，仅做两处修改——586 行渐隐起点 `rgba(248, 251, 255, 0.02)` 简化为 `transparent`，1099 行 `.home-fab__btn` 的 `#fff` 改为 `var(--pnkx-text-inverse)`；
    - `src/views/homepage/calendar.vue`：438/442/446/451 行裸色值（含 `#409eff`）全部改为方向 C 令牌；
    - `src/assets/styles/pnkx.scss:126`：`#409EFF` 改为 `var(--pnkx-primary)`；
    - `src/assets/styles/variables.scss:13` 与 `variables.js:5`：`$menuActiveText` / `menuActiveText` 对齐方向 C 主色 `#2563eb`。

11. **过程资产归档**：
    - 将 `verify-batch3-acs.mjs` 与 `verify-batch4-acs.mjs` 去除绝对工作区路径后归档至 `pnkx-ui/scripts/verify-batch3-acs.mjs` 与 `pnkx-ui/scripts/verify-batch4-acs.mjs`，支持任意本地工作区直接运行。

---

## 4. 最终代码全量门禁与专项回归结果

| 校验项 | 执行命令 | 结果 | 关键指标 |
| --- | --- | --- | --- |
| 单元测试 | `npm run test:unit` | **PASS** | **93/93**（0 fail） |
| 生产构建 | `npm run build` | **PASS** | 退出码 **0**，PWA 预缓存 590 条 |
| 轻量工作台校验 | `npm run validate:ui` | **PASS** | `Light workbench validation passed` |
| 移动路由映射校验 | `npm run check:mobile-map` | **PASS** | 71 个移动路由、70 个映射路径校验通过 |
| 分页双向绑定校验 | `npm run test:pagination` | **PASS** | `Pagination sync check passed` |
| ESLint 对比 | `npm run lint` | **PASS** | **0 errors / 218 warnings**（较基线 3 errors / 218 warnings 清零全部 error，warnings 未升高） |
| 全量 Playwright E2E | `npx playwright test` | **PASS** | **144/144 执行用例全部通过**（含 105 项功能/交互用例含 `12-interaction-batch1` + 全部 39 份移动端视觉快照，0 fail） |
| R7 并发压力复测 | `npx playwright test ... -g "R7" --project=mobile --repeat-each=3 --workers=2` | **PASS** | **3/3**（6.9s，0 超时） |
| 工作台锚点回归 | `WORKBENCH_CASE=AC- node ../docs/ui-review/workbench-anchor/check.mjs` | **PASS** | **8/8**（`AC-01` ~ `AC-08` 全过） |
| Batch 3 专项 AC 回归 | `node scripts/verify-batch3-acs.mjs` | **PASS** | **34/34**（含 Batch 2 P2 精修，0 回退） |
| Batch 4 专项 AC 回归 | `node scripts/verify-batch4-acs.mjs` | **PASS** | **40/40**（0 回退） |
| 受影响页面实景校验 | `node capture-post-rollout.mjs` | **PASS** | **23/23**（零 console/pageerror） |

---

## 5. 受影响页面前后对照截图路径与目检记录

- **截图证据目录**：`/Users/peihaoyu/.gemini/antigravity-cli/brain/0d5bd2c5-9c47-428a-ac7b-9c481b68766f/scratch/post-rollout-evidence/`
  - `before/`：合并基线对照截图（源自 Batch 3/4 验收通过基线，含 `pc-ai-chat-*`、`pc-web-article-*`、`pc-log-ailog-*`、`m-search-*`、`m-book-reader-*`、`m-automation-*`）
  - `after/`：本轮最终代码实采 23 张截图（覆盖 1440 / 768 / 390 亮暗）：
    - PC `/px/ai/chat`：`pc-ai-chat-{1440,768}-{light,dark}.png`
    - PC `/myapp/webArticle`（收藏统计抽屉展开）：`pc-web-article-stats-{1440,768}-{light,dark}.png`
    - PC `/system/log/ailog`：`pc-log-ailog-{1440,768}-{light,dark}.png`
    - PC `/mytool/shopping`：`pc-shopping-{1440,768}-{light,dark}.png`
    - Mobile `/m/home`：`m-home-390-{light,dark}.png`
    - Mobile `/m/search`（日期选择器展开）：`m-search-picker-390-{light,dark}.png`
    - Mobile `/m/medicine/add`（图片预览展开）：`m-medicine-add-preview-390-light.png`
    - Mobile `/m/book/reader`（暗夜深蓝灰切换）：`m-book-reader-dark-switch-390.png`
    - Mobile `/m/automation`（首次运行时间选择器展开）：`m-automation-timepicker-390-light.png`
- **目检发现并当场修复**：首轮目检 `pc-ai-chat-1440-light.png` 发现 Element Plus 2.7.3 的 `el-switch` 内联文案实际包裹在 `.el-switch__inner-wrapper` 中，仅覆盖 `.el-switch__inner .is-text` 未命中导致亮色「快速回答」仍为白字；随即在 `modern-overrides.scss` 补齐 `.el-switch__inner-wrapper` 与轨道/滑块对比度，重新构建、全量复跑所有门禁并重采复检确认清晰可读。

---

## 6. 后端登录图形验证码只读排查结论与建议（未改动任何后端代码）

### 6.1 排查事实（只读核查 `pnkx-admin` 与 `pnkx-ui`）
1. **非配置开关关闭，属于代码层直接跳过校验**：
   - `pnkx-admin/pnkx-framework/src/main/java/com/pnkx/framework/web/service/SysLoginService.java:96-98` 中 `login(String userName, String password, String code, String uuid)` 方法接收了 `code` 和 `uuid`，但方法体直接 `return userNameAndPassWordLogin(userName, password);`，完全未读取或校验 `code`/`uuid`。
   - 全仓库检索 `application.yml` 及全部后端源码，**不存在** `captchaEnabled` / `captchaOnOff` 等开关配置；`Constants.CAPTCHA_CODE_KEY`（`captcha_codes:`）仅在 `CaptchaController.java:49` 写入 Redis，在任何业务代码中均未被读取或删除；`CaptchaException` 亦从未被抛出。
2. **前后端现状一致为免图形验证码密码登录**：
   - `pnkx-ui/src/views/login.vue` 模板未渲染图形验证码输入框，也未在 `created()` 调用 `getCode()`（仅残留未调用的 `getCodeImg` 导入与 `getCode` 方法）；统一登录 `SysSsoLoginController`（`/sso/doLogin`）与客户端登录 `/clientLogin` 同样未校验图形验证码。
3. **当前防爆破与残余安全风险**：
   - 现有防护：`SysLoginService.guardedLogin` 对同一 `userName + IP` 连续失败 5 次锁定 10 分钟（Redis 计数），由 `/login`、`/clientLogin` 与 `/sso/doLogin` 共用。
   - **安全观察（需后续后端排期处理）**：`SecurityConfig.java:112` 仍匿名放行 `GET /captchaImage`，每次请求均会生成 Kaptcha 图片并在 Redis 写入 2 分钟 TTL 的 `captcha_codes:<uuid>` 键且永不消费；攻击者可无鉴权高频请求 `/captchaImage` 造成 CPU（图形渲染）与 Redis 键膨胀风险。此外 `guardedLogin` 按 `userName+IP` 计数，若遭同 IP 撞库不同用户名无法触发单 IP 维度的总频率限制。

### 6.2 后续处理建议（供负责人拍板，单独立项）
- **方案 A（个人/家庭系统维持免图形验证码体验，推荐）**：
  1. 下线或关闭 `CaptchaController`（`/captchaImage`）及 `SecurityConfig` 匿名放行规则，清理前端 `login.vue` 死代码 `getCode` / `code` 校验规则；
  2. 在 `SysLoginService.guardedLogin` 基础上补充 **纯 IP 维度滑动窗口限流**，防御跨账号撞库。
- **方案 B（需要启用真实登录图形验证码）**：
  1. 引入配置开关（如 `pnkx.captchaEnabled` / `sys.account.captchaEnabled`）；
  2. 在 `SysLoginService.login` 中于认证前校验 `CAPTCHA_CODE_KEY + uuid` 并**校验后立即删除（用后即焚）**；
  3. 同步恢复 PC/移动端/uniapp 登录页验证码展示与提交，并对 `/captchaImage` 加 IP 频控。

---

## 7. 首轮 UI 定向抽检微调收口（同分支追加）

> **追加代码提交 SHA**：`960a57be77eccfca08f697574c35496387b8a319`（基于 `cd9039fb`，4 个文件：3 处视图代码 + 1 份视觉快照）

### 7.1 逐项修复与核验

1. **【P1 阻断】PC `/px/ai/chat` 暗色空会话欢迎卡与快捷芯片白块**：
   - **根因**：`vue-element-plus-x@2.0.1` 的 `<Welcome>` 与 `<Prompts>` 实际渲染类名为 `.elx-welcome`（默认 `--elx-welcome-filled-bg: #e6f4ff`、`--elx-welcome-filled-border: #91caff`）与 `.elx-prompts`（`.elx-prompts__item` 默认 `background: #fff`、`border: 1px solid #f0f0f0`、`.elx-prompts__item-label` 默认 `#000000e0`），原样式误写 `:deep(.epx-welcome)` / `:deep(.epx-prompts)` 未命中。
   - **修复**：在 `pnkx-ui/src/views/px/ai/chat/index.vue` 中将 `:deep(.epx-welcome)` / `:deep(.epx-prompts)` 替换为实际渲染类名 `:deep(.elx-welcome)` / `:deep(.elx-prompts)`，全面接入方向 C 令牌（欢迎卡底色 `--pnkx-surface`、边框 `--pnkx-border`、标题 `--pnkx-text`、副标题 `--pnkx-text-secondary`；快捷芯片底色 `--pnkx-surface-muted`、边框 `--pnkx-border`、hover/active 态 `--pnkx-primary-soft` + `--pnkx-primary`），并保持原生 `16px`/`14px` 排版字号与 `flex-wrap` 自适应。
   - **实测与目检**：`1440/768` 亮暗全采验证，暗色欢迎卡计算底色 `rgb(21, 31, 46)`（`--pnkx-surface`）、快捷芯片计算底色 `rgb(27, 40, 56)`（`--pnkx-surface-muted`）、标题/芯片文案 `rgb(231, 237, 245)`，暗色空会话零白块/零刺眼冰蓝，亮色无回归。

2. **【P2】PC `/mytool/shopping` 侧栏新增清单圆形按钮缺失 `+` 图标**：
   - **修复**：`pnkx-ui/src/views/px/life/shopping/index.vue:24` Options API 模板将 `:icon="Plus"` 修正为 `icon="Plus"`（与同文件第 67 行 `icon="Delete"`、第 100 行 `icon="Plus"` 一致）。
   - **实测与目检**：`1440/768` 亮暗均恢复渲染 `12×12` `<svg>` `+` 图标（亮色 `rgb(255, 255, 255)` / 暗色 `rgb(7, 17, 31)`）。

3. **【顺手】移动账本统计 `/m/bookkeeping/statistics` 环比 `NaN%` 与上月为 0 兜底**：
   - **根因**：两处叠加——① `loadPrevMonth()` 累加 `r.money` 未做 `Number()` 数值转换，接口/夹具返回字符串金额（如 `"25.50"`、`"88.00"`）触发字符串拼接导致减法/除法产出 `NaN`；② 上月支出/收入为 `0` 时未区分「无基准可比」场景。
   - **修复**：在 `pnkx-ui/src/mobile/views/bookkeeping/statistics.vue` 中为 `loadPrevMonth()`、`loadLineChart()`、`totalExpense` 与 `getPercent()` 补齐 `Number()` + `Number.isFinite()` 数值收敛；`expenseTrend` / `incomeTrend` 在上月金额为 `null`、非有限数或 `<= 0` 时返回 `null`，模板渲染中性占位 `—`（`.stat-trend__value--neutral`，`var(--pnkx-text-muted)`），杜绝 `NaN%` 与除零误报。
   - **实测与快照更新**：常规数据场景（同额基线）由 `NaN%` 恢复为 `0%`，已更新并目检 `pnkx-ui/tests/e2e/visual.spec.mjs-snapshots/light-m-bookkeeping-statistics-mobile-darwin.png`；上月无记录（`rows: []`，金额为 0）场景在 390px 亮/暗实测均渲染中性 `—`。

### 7.2 重截对照证据路径（全部经 `read_file` 目检）

- **证据目录**：`/Users/peihaoyu/.gemini/antigravity-cli/brain/c38c718d-4582-42cf-bb47-195303729509/scratch/polish-evidence/`
  - PC `/px/ai/chat`：`pc-ai-chat-1440-dark.png`、`pc-ai-chat-1440-light.png`、`pc-ai-chat-768-dark.png`、`pc-ai-chat-768-light.png`
  - PC `/mytool/shopping`：`pc-shopping-1440-dark.png`、`pc-shopping-1440-light.png`、`pc-shopping-768-dark.png`、`pc-shopping-768-light.png`
  - Mobile `/m/bookkeeping/statistics`：`m-bookkeeping-statistics-390-light.png`、`m-bookkeeping-statistics-390-dark.png`、`m-bookkeeping-statistics-prev-zero-390-light.png`、`m-bookkeeping-statistics-prev-zero-390-dark.png`
- **更新后的 E2E 视觉快照**：`pnkx-ui/tests/e2e/visual.spec.mjs-snapshots/light-m-bookkeeping-statistics-mobile-darwin.png`

### 7.3 `/Users/peihaoyu/PHY/pnkx/code`（`dev-ui` 主工作树）只读核查结论

> **严格只读核查，未对该目录执行任何写操作。**

1. **成因定位**：
   - `/Users/peihaoyu/PHY/pnkx/code` 的 `HEAD` 指向 `dev-ui`，其工作树与暂存区停留在 `cab7693`（`HEAD@{0}: checkout: moving from main to dev-ui`）。
   - 此前跨 worktree 将 `PhyQxx/pnkx-ui-theme-rollout-batch2` 合入 `dev-ui` 生成合并提交 `79711b2` 时，`refs/heads/dev-ui` 被推进到 `79711b2`，但主检出 `/Users/peihaoyu/PHY/pnkx/code` 的 index 与工作树未同步刷新。
   - 只读比对结果：
     - `git -C /Users/peihaoyu/PHY/pnkx/code diff --stat`（工作树 vs index）：**0 改动**；
     - `git -C /Users/peihaoyu/PHY/pnkx/code diff --cached cab7693 --stat`（index vs `cab7693`）：**0 改动**；
     - `git -C /Users/peihaoyu/PHY/pnkx/code diff cab7693 --stat`（工作树 vs `cab7693`）：**0 改动**；
     - `git -C /Users/peihaoyu/PHY/pnkx/code diff --name-status cab7693 79711b2 | wc -l`：**154 个文件**，与当前 `git status --short` 中 154 条已暂存反向差异（含 `D pnkx-ui/docs/THEME_ROLLOUT_BATCH2/3/4_SELFTEST.md`）逐项完全吻合。
   - **未跟踪本地目录**：同时发现 1 个未跟踪目录 `?? "D:\\phy\\1.pnkx\\file\\uploadPath-backup/"`，属于本地运行/备份残留，**不可误删**。
2. **安全同步建议（交由负责人或授权操作者在主工作树执行）**：
   - 确认当前仍满足 `git -C /Users/peihaoyu/PHY/pnkx/code diff cab7693 --stat` 为空后，执行：
     ```sh
     git -C /Users/peihaoyu/PHY/pnkx/code reset --hard HEAD
     ```
     该命令仅将已跟踪的 index 与工作树从 `cab7693` 同步到 `79711b2`，**不会触碰**未跟踪目录 `D:\phy\1.pnkx\file\uploadPath-backup/`（**切勿执行 `git clean`**）。

### 7.4 追加修复后全量门禁结果

| 校验项 | 执行命令 | 结果 | 关键指标 |
| --- | --- | --- | --- |
| 单元测试 | `npm run test:unit` | **PASS** | **93/93**（0 fail） |
| 生产构建 | `npm run build` | **PASS** | 退出码 **0**，PWA 预缓存 590 条 |
| ESLint | `npm run lint` | **PASS** | **0 errors / 218 warnings** |
| 轻量工作台校验 | `npm run validate:ui` | **PASS** | `Light workbench validation passed` |
| 移动路由映射校验 | `npm run check:mobile-map` | **PASS** | 71 个移动路由、70 个映射路径校验通过 |
| 分页双向绑定校验 | `npm run test:pagination` | **PASS** | `Pagination sync check passed` |
| 全量 Playwright E2E | `E2E_WEB_PORT=4175 E2E_MOCK_PORT=18068 npx playwright test` | **PASS** | **144/144** 全部通过（0 fail，隔离端口未干扰本机 `:8068` 后端） |
| 预览实景截图断言 | `capture-polish.mjs`（生产构建 preview） | **PASS** | **12/12**（0 console/pageerror） |
