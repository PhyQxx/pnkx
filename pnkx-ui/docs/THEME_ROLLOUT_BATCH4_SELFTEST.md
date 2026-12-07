# pnkx-ui 主题推广 Batch 4 自测报告（全量 160 项收口）

> **范围来源**：item 40 全量 160 项逐页核查清单（Batch 4 权威范围基准：PC 31 条 = 原 28 条 + 补录 3 条；移动 Web `/m/*` 10 条，另复核 `/m/mine/setting` 以闭环 `AC-B4-03`）、item 35 全模块与移动端 UI 推广设计（母版 P1–P4、特殊布局 #7、移动核心 #6 及 `AC-B4-01`~`03`）、item 44 暗色头卡共性防线，以及已确认的 `/m/webview` 详细设计口径。  
> **主题体系**：方向 C（轻暖生活工作台 `design-tokens.scss` + `theme-light.scss` + `theme-dark.scss` + `modern-overrides.scss` + 预置护眼阅读器令牌 `--pnkx-reader-*`）。

---

## 1. 分支、基线与提交信息

| 项目 | 值 |
| --- | --- |
| 当前分支 | `PhyQxx/pnkx-ui-theme-rollout-batch2`（仅本地提交，未推送、未合入 `dev-ui`/`main`） |
| 基线提交 | `089226c`（Batch 3 自测报告提交，祖先含 Batch 3 代码 `5fcdba5`、Batch 2 代码 `75884bc`、Batch 1 冻结基线 `7dcfc1d`、`dev-ui` `cab7693`） |
| Batch 4 代码实现提交 | `2249218fb1306190c9b5ed5f053eb934247cbb89`（`feat(pnkx-ui): roll out Direction C theme to Batch 4 PC/mobile views and close full 160-item scope`，44 个文件） |
| 冻结基线核验 | `PhyQxx/pnkx-ui-theme-rollout-batch1`（`7dcfc1d`）、`dev-ui`（`cab7693`）、`main` 均未改动；Batch 1–3 既有提交保持不动 |
| 依赖锁文件 | 未生成或改动任何 `package-lock.json` / `pnpm-lock.yaml` |

---

## 2. 全量 160 项主题推广收口总览（Batch 1–4 闭环）

| 批次 | PC 条目数 | 移动 Web `/m/*` 条目数 | 合计 | 状态与自测报告 |
| --- | ---: | ---: | ---: | --- |
| Batch 1（基座 + 11 典型页 + 锚点） | 12 | 0（全局令牌自动继承） | 12 | 已完成并冻结（`THEME_ROLLOUT_BATCH1_SELFTEST.md`） |
| Batch 2（高频生活工作台 + 归批调整） | 17 | 33 | 50 | 已完成（`THEME_ROLLOUT_BATCH2_SELFTEST.md`，含 P2 精修收口于 Batch 3） |
| Batch 3（博客/情侣/阅读器/工具台/AI） | 29 | 25 | 54 | 已完成（`THEME_ROLLOUT_BATCH3_SELFTEST.md`） |
| **Batch 4（系统配置/审计日志/监控/个人中心/WebView 收口）** | **31** | **10** | **41** | **本批完成（本报告）** |
| 不涉及 / 待清理 / 开发示例 | 3 | 0 | 3 | `/redirect/:path(.*)`（纯重定向）、`demo/AdaptiveTable`（开发示例不纳入）、`/tool/build`（源码无残留，见第 6 节菜单清理结论） |
| **全量合计（对照 item 40 清单）** | **92** | **68** | **160** | **160 / 160 全量收口，Batch 1–3 全量回归零回退** |

---

## 3. 重点专项落地核验

### 3.1 「完全未动」去硬编码与暗色专项（清零）

| # | 端 | 路由 | 源码文件 | 改造与核验结果 |
| ---: | --- | --- | --- | --- |
| 1 | PC | `px/life/toolUseLog/stats`（item 40 补录重点） | `views/px/life/toolUseLog/stats.vue` | 彻底清除全部 9 处硬编码色值（`#F4F6F9`/`#303133`/`#909399`）与旧天蓝渐变（`hex=0`），接入方向 C 表面卡与 `--pnkx-primary` 条形统计（暗底 `rgb(13,20,32)`、`lum=0.0069`）、`useNarrowScreen` `v-if` + `doLayout()`、768 铺满 `ratio=1`、四态重试 |
| 2 | PC | `/system/log/ailog` | `views/px/ai/log/index.vue` | 清除全部 4 处硬编码浅底（`#f6f8fb`/`#fff`/`#fbfcfe`/`#f7f9fc`）与目检发现的 `.filter-form` 亮白填充（`--el-fill-color-extra-light` → `--pnkx-surface-muted`），接入 `useNarrowScreen` `v-if` + `doLayout()` 与四态重试 |
| 3 | Mobile | `/m/webview`（已确认设计口径） | `mobile/views/common/webview.vue` | 按 5 项设计口径完整落地（见 3.2 节） |

### 3.2 `/m/webview` 已确认设计口径逐条核验

| 维度 | 设计要求 | 实测验证结果（`verify-batch4-acs.mjs` + 截图目检） |
| --- | --- | --- |
| 壳层与暗色防白闪 | 保持 `van-nav-bar` + `iframe`；顶栏返回与外链按钮补 `aria-label` 且热区 ≥ 44×44px；`.webview-iframe` 底色 `var(--pnkx-surface)`；状态卡居中且 `max-width: 480px` | **PASS**：`aria-label="返回上一页"` 与 `aria-label="在新窗口打开"` 实测热区均 ≥ 44×44px；暗色 `.webview-iframe` 背景 `rgb(21,31,46)`（零白闪）；状态卡居中且宽 ≤ 480px |
| 加载态 | `onload` 前叠加方向 C 加载卡（`--pnkx-surface` 底、`--pnkx-border` 边、`van-loading`、「正在打开外部网页…」）+ 次按钮「直接在新窗口打开」 | **PASS**：慢速页面加载前清晰叠加方向 C 加载卡与次按钮 |
| 空态与非法地址态 | 缺 `url` 或非 `http(s)://` 协议时不渲染 `iframe`，展示「无法打开该网页 / 缺少有效网页地址参数 / 返回上一页」 | **PASS**：缺参及 `javascript:alert(1)` 实测 `iframeCount=0`，完整展示方向 C 空态卡 |
| 加载失败与拒绝嵌入兜底态 | 监听 `iframe error` 并设 9 秒超时提示（应对 X-Frame-Options/CSP），展示「页面加载失败或不支持站内打开 / 可重试加载，或在浏览器新窗口打开 / 新窗口打开（`noopener,noreferrer`） / 重新加载」 | **PASS**：超时与错误均稳定切换至方向 C 异常卡，外链附带 `noopener,noreferrer` |
| 亮暗与无障碍 | 全量 `--pnkx-*` 与 `--van-*` 令牌，对比度 ≥ 4.5:1 | **PASS**：390/768 亮暗零溢出、高对比清晰可读 |

### 3.3 item 44 暗色头卡共性防线（`/m/mine` 与 `/m/mine/about`）

- **`/m/mine`**（`mobile/views/mine/index.vue`）：彻底移除浅色背景图 `glacier-aurora-bg.jpg` 及半透白胶囊按钮，改为方向 C 高对比表面头卡（`background: var(--pnkx-surface)` + `border: 1px solid var(--pnkx-border)` + `border-left: 4px solid var(--pnkx-primary)`），新增主题/端形态/家庭空间快捷芯片（热区 ≥ 44px），整页及退出按钮在 768 `?force=mobile` 居中限宽 `680px`。实测暗色 `bgImage=none`、对比度 **14.07:1**、768 宽 `656px`。
- **`/m/mine/about`**（`mobile/views/mine/about.vue`）：同步移除 `glacier-aurora-bg.jpg` 浅色头图，改为方向 C `--pnkx-surface` 品牌头卡，外链补 `noopener,noreferrer`。实测暗色 `bgImage=none`、对比度 **14.07:1**、768 宽 `656px`。

---

## 4. 范围覆盖核对（PC 31 条 + 移动 10 条 + `/m/mine/setting` 复核）

### 4.1 PC 后台改造与自测清单（31 条 = item 40 原 28 条 + 补录 3 条）

| # | 模块 | 路由 / 源码标识 | 源码文件 | 改造与自测要点 | 1440 亮/暗 | 768 亮/暗 | 结果 |
| ---: | --- | --- | --- | --- | --- | --- | --- |
| 1 | 聊天室 | `/custom` | `views/px/chat/custom/index.vue` | P1 母版、`useNarrowScreen` `v-if` + `doLayout()`、移除固定 `width="600"` 与 `#F56C6C`/`#909399` 硬编码、四态重试 | 已核验 | 已核验 | 通过 |
| 2 | 聊天室 | `/record` | `views/px/chat/record/index.vue` | P1 母版、`useNarrowScreen` `v-if` + `doLayout()`、长消息详情阅读、四态重试 | 已核验 | 已核验 | 通过 |
| 3 | 通知公告 | `/notice/noticelist` | `views/system/notice/index.vue` | P1 母版、语义化公告类型标签、`useNarrowScreen` `v-if` + `doLayout()`、四态重试 | 已核验 | 已核验 | 通过 |
| 4 | 通知公告 | `/notice/noticedetail` | `views/system/notice/details/index.vue` | P2 阅读壳（限宽 `820px`）、修复 `dictValueToTagType` 缺 `return`、暗色正文/代码块/引用块、加载与错误重试态 | 已核验 | 已核验 | 通过 |
| 5 | 个人中心 | `/user/profile` | `views/system/user/profile/{index,resetPwd,userAvatar,userInfo}.vue` | 修复 Vue 3 `#header`、768 纵排（`:sm="24" :md="8/16"`）、手机/邮箱默认脱敏可切换明文、移动端入口按钮、改密实时强度提示与失败保留输入、清 `#eee` 硬编码 | 已核验 | 已核验 | 通过 |
| 6 | 系统管理 | `/system/menu` | `views/system/menu/index.vue` | P1 树表、目录/菜单/按钮三语义标签、768 隐藏图标与组件路径列（`v-if` + `doLayout()`）、铺满 `ratio=1`、四态 | 已核验 | 已核验 | 通过 |
| 7 | 系统管理 | `/system/dict` | `views/system/dict/index.vue` | P1 母版、`useNarrowScreen` `v-if` + `doLayout()`、**清理缓存补高危二次确认**、四态 | 已核验 | 已核验 | 通过 |
| 8 | 系统管理 | `/system/dict/data` | `views/system/dict/data.vue` | P1 母版、补「返回字典管理」直返入口、`useNarrowScreen` `v-if` + `doLayout()`、四态 | 已核验 | 已核验 | 通过 |
| 9 | 系统管理 | `/system/config` | `views/system/config/index.vue` | P1 母版、**敏感参数值默认脱敏可切换明文**、**清理缓存补高危二次确认**、`useNarrowScreen` `v-if` + `doLayout()`、铺满 `ratio=1`、四态 | 已核验 | 已核验 | 通过 |
| 10 | 系统管理 | `/system/email` | `views/system/email/index.vue` | P1 母版、修复 Vue 3 `#footer`、发件失败显式提示原因、不回显 SMTP 密钥、`useNarrowScreen` `v-if` + `doLayout()`、四态 | 已核验 | 已核验 | 通过 |
| 11 | 系统管理 | `/system/file` | `views/tool/file/index.vue` | P1 母版、修复 Vue 3 `#error`/`#footer`、去 `#fff` 硬编码、数值右对齐、`useNarrowScreen` `v-if` + `doLayout()`、四态 | 已核验 | 已核验 | 通过 |
| 12 | 系统管理 | `/system/aiModel` | `views/px/life/aiModel/index.vue` | 方向 C 卡片网格、默认模型高亮描边、**API Key 脱敏展示**、加载与错误重试态 | 已核验 | 已核验 | 通过 |
| 13 | 系统管理 | `/system/version` | `views/system/version/index.vue` | P1 母版、强制更新红色警示标签、更新日志多行预览、768 列宽精修（零截断）、`useNarrowScreen` `v-if` + `doLayout()`、四态 | 已核验 | 已核验 | 通过 |
| 14 | 系统管理 | `/system/sso` | `views/system/sso/index.vue` | P1 母版、**Client Secret 脱敏展示 + 一次性弹窗一键复制**、去 `#606266`/`#909399` 硬编码、`useNarrowScreen` `v-if` + `doLayout()`、四态 | 已核验 | 已核验 | 通过 |
| 15 | 系统管理 | `/system/dataGroup` | `views/system/dataGroup/index.vue` | P1 母版、家庭/情侣空间语义标签、对齐移动端共享口径、`useNarrowScreen` `v-if` + `doLayout()`、四态 | 已核验 | 已核验 | 通过 |
| 16 | 系统管理 | `/system/log/operlog` | `views/monitor/operlog/index.vue` | P1 母版、成功/异常徽标、JSON 请求/返回体等宽暗色代码块（`.pnkx-code-block`）、**清空日志高危二次确认**、清除破坏 link 按钮的旧 CSS、`useNarrowScreen` `v-if` + `doLayout()` | 已核验 | 已核验 | 通过 |
| 17 | 系统管理 | `/system/log/logininfor` | `views/monitor/logininfor/index.vue` | P1 母版、合并 IP 与归属地减少列数、成功/失败语义标签、**清空日志高危二次确认**、`useNarrowScreen` `v-if` + `doLayout()` | 已核验 | 已核验 | 通过 |
| 18 | 系统管理 | `/system/log/ailog` | `views/px/ai/log/index.vue` | 彻底清零浅底硬编码与暗色白条筛选区、`useNarrowScreen` `v-if` + `doLayout()`、错误重试态 | 已核验 | 已核验 | 通过 |
| 19 | 系统管理 | `/system/log/visits` | `views/px/blog/visits/index.vue` | P1 母版、归属地合并展示、`useNarrowScreen` `v-if` + `doLayout()`、四态重试 | 已核验 | 已核验 | 通过 |
| 20 | 系统工具 | `/tool/job` | `views/monitor/job/index.vue` | P1 母版、**「执行一次」与启停状态高危二次确认**、`useNarrowScreen` `v-if` + `doLayout()`、铺满 `ratio=1`、四态 | 已核验 | 已核验 | 通过 |
| 21 | 系统工具 | `/job/log` | `views/monitor/job/log.vue` | P1 母版、返回定时任务入口、语义状态徽标、清除破坏 link 按钮的旧 CSS、`useNarrowScreen` `v-if` + `doLayout()` | 已核验 | 已核验 | 通过 |
| 22 | 系统工具 | `/tool/gen` | `views/tool/gen/index.vue` | P1 母版、**修复 Vite ESM 下 `require()` 导致白屏缺陷**、操作列 5 按钮 `300px` 零裁切、`useNarrowScreen` `v-if` + `doLayout()` | 已核验 | 已核验 | 通过 |
| 23 | 系统工具 | `/gen/edit/:tableId` | `views/tool/gen/editTable.vue` | 方向 C 页头与返回列表操作、清除 `#8492a6` 硬编码 | 已核验 | 已核验 | 通过 |
| 24 | 系统工具 | `/tool/swagger` | `views/tool/swagger/index.vue` | **仅统外框不碰 iframe 内核**：方向 C 页头 + 外部嵌入徽标 + 加载态 + 不可达/9s 超时异常引导卡 + 新窗口打开（`noopener,noreferrer`） | 已核验 | 已核验 | 通过 |
| 25 | 系统监控 | `/monitor/online` | `views/monitor/online/index.vue` | P1 母版、**强退当前登录账号高危警示二次确认**、修复分页判断 `total > pageSize`、`useNarrowScreen` `v-if` + `doLayout()`、铺满 `ratio=1` | 已核验 | 已核验 | 通过 |
| 26 | 系统监控 | `/monitor/server` | `views/monitor/server/index.vue` | 特殊布局 #7：修复 Vue 3 `#header`、新增 4 KPI 概览卡、**修复高占用(>80%)原误用蓝色为红色警示**、768 单列、等宽数值右对齐、错误重试 | 已核验 | 已核验 | 通过 |
| 27 | 系统监控 | `/monitor/cache` | `views/monitor/cache/index.vue` | 特殊布局 #7：修复 Vue 3 `#header`、ECharts 动态读方向 C 亮暗令牌并响应切换/缩放销毁、**清空参数/字典缓存高危二次确认**、768 单列 | 已核验 | 已核验 | 通过 |
| 28 | 系统监控 | `/monitor/druid` | `views/monitor/druid/index.vue` | **仅统外框不碰 iframe 内核**：与 Swagger 统一方向 C 外框、加载态、不可达/超时引导卡与新窗口打开 | 已核验 | 已核验 | 通过 |
| 29 | 生活助手 | `px/life/toolUseLog/stats`（item 40 补录重点） | `views/px/life/toolUseLog/stats.vue` | 彻底清零 9 处硬编码与旧天蓝渐变（`hex=0`），接入方向 C 条形统计、`useNarrowScreen` `v-if` + `doLayout()`、四态 | 已核验 | 已核验 | 通过 |
| 30 | 系统管理 | `system/dept`（item 40 补录） | `views/system/dept/index.vue` | P1 树形表格母版、`useNarrowScreen` `v-if` + `doLayout()`、铺满 `ratio=1`、四态 | 已核验 | 已核验 | 通过 |
| 31 | 系统管理 | `system/post`（item 40 补录） | `views/system/post/index.vue` | P1 表格母版、`useNarrowScreen` `v-if` + `doLayout()`、铺满 `ratio=1`、四态 | 已核验 | 已核验 | 通过 |

### 4.2 移动 Web `/m/*` 改造与自测清单（10 条 + `/m/mine/setting` 复核）

| # | 路由 | 源码文件 | 改造与自测要点（390 热区 ≥ 44px 零溢出 + 768 `?force=mobile` ≤ 680px 居中） | 390 亮/暗 | 768 `?force=mobile` 亮/暗 | 结果 |
| ---: | --- | --- | --- | --- | --- | --- |
| 1 | `/m/mine` | `mobile/views/mine/index.vue` | 移除浅色渐变头图，改为方向 C 高对比表面头卡（暗色 `14.07:1`），新增主题/端形态/空间快捷芯片，768 居中限宽 `680px`（解决退出按钮过长） | 零溢出 | 680px 居中 | 通过 |
| 2 | `/m/mine/avatar` | `mobile/views/mine/avatar.vue` | 方向 C 表面与边框、全部按钮热区 ≥ 44px、上传失败保留裁剪并支持重试、768 居中 `680px` | 零溢出 | 已核验 | 通过 |
| 3 | `/m/mine/info` | `mobile/views/mine/info.vue` | 只读分组卡、手机/邮箱默认脱敏并支持切换明文、加载与错误重试态、768 居中 `680px` | 零溢出 | 680px 居中 | 通过 |
| 4 | `/m/mine/info/edit` | `mobile/views/mine/info-edit.vue` | 加载与错误重试态、保存失败保留已填表单、44px 保存按钮、768 居中 `680px` | 零溢出 | 已核验 | 通过 |
| 5 | `/m/mine/pwd` | `mobile/views/mine/pwd.vue` | 实时密码强度提示（弱/中/强方向 C 语义色）、失败不清空已填有效项、44px 热区 | 零溢出 | 已核验 | 通过 |
| 6 | `/m/mine/setting/family` | `mobile/views/mine/family.vue` | 对齐 PC `/system/dataGroup` 共享口径、补加载与错误重试态、44px 触控热区、768 居中 `680px` | 零溢出 | 680px 居中 | 通过 |
| 7 | `/m/mine/help` | `mobile/views/mine/help.vue` | 方向 C 卡片与 48px 行热区、更新主题与端形态切换指引、768 居中 `680px` | 零溢出 | 已核验 | 通过 |
| 8 | `/m/mine/about` | `mobile/views/mine/about.vue` | 移除浅色头图改为方向 C 品牌表面卡（暗色 `14.07:1`）、外链补 `noopener,noreferrer`、768 居中 `680px` | 零溢出 | 680px 居中 | 通过 |
| 9 | `/m/webview`（重点） | `mobile/views/common/webview.vue` | 完整落实已确认设计口径：防白闪暗底、44px `aria-label`、空/非法协议拦截、加载卡、错误与 9s 超时兜底卡、`noopener,noreferrer` | 零溢出 | 480px 居中 | 通过 |
| 10 | `/m/textview` | `mobile/views/common/textview.vue` | 方向 C 阅读卡、`pre-wrap` 换行保留与空文本兜底、768 居中 `680px` | 零溢出 | 已核验 | 通过 |
| 复核 | `/m/mine/setting`（Batch 2 前移） | `mobile/views/mine/setting.vue` | `AC-B4-03` 实测通过：深浅色主题切换生效、`恢复自动`/`强制移动版`/`切换电脑版` 三态按钮均 ≥ 44px、`<768px` PC 专属页稳定回落 `/m/home` | 零溢出 | 680px 居中 | 通过 |

---

## 5. 门禁、回归与 Batch 4 专项 AC 验证结果

所有日志留存于 `/Users/peihaoyu/.gemini/antigravity-cli/brain/4d91b633-a089-4a58-a0b6-98c8fc14ca8f/scratch/batch4-evidence/logs/`：

| 校验项 | 执行命令 | 结果 | 关键指标 / 日志路径 |
| --- | --- | --- | --- |
| 单元测试 | `npm run test:unit` | **PASS（93/93）** | 0 fail（`logs/test-unit.log`） |
| 轻量工作台校验 | `npm run validate:ui` | **PASS** | `Light workbench validation passed`（`logs/validate-ui.log`） |
| 移动路由映射校验 | `npm run check:mobile-map` | **PASS** | 71 个移动路由 / 70 个映射路径一致（`logs/check-mobile-map.log`） |
| 代码规范检查 | `npm run lint` | **PASS（0 新增错误）** | 3 历史错误（与基线完全一致）、218 warnings（较 Batch 3 的 269 再降 51 条）（`logs/lint.log`） |
| 生产构建 | `npm run build` | **PASS（退出码 0）** | PWA 预缓存 590 条，构建零报错（`logs/build.log`） |
| Batch 4 专项 AC 验证 | `BASE_URL=http://127.0.0.1:47241 node verify-batch4-acs.mjs` | **PASS（40/40）** | `AC-B4-01` 敏感配置/SSO/AI 模型脱敏、高危确认（强退/清缓存/立即执行）、`toolUseLog/stats` 与 `ai/log` 零硬编码（`lum=0.0069`）、服务监控 >80% 红警、8 张 768 表格 `ratio=1` 零溢出；`AC-B4-02` Swagger/Druid 统外框不改内核 + 不可达引导卡；`AC-B4-03` `/m/mine/setting` 主题与三态模式切换、`<768px` 回落 `/m/home`、`/m/mine` & `/m/mine/about` 暗色头卡 `14.07:1`、`/m/webview` 全部 4 态与 `aria-label` ≥ 44px、10 个移动路由 390 零溢出（`logs/verify-batch4-acs.log`） |
| Batch 1 工作台锚点回归 | `WORKBENCH_URL=http://127.0.0.1:47244 WORKBENCH_CASE=AC- node ../docs/ui-review/workbench-anchor/check.mjs` | **PASS（8/8）** | `AC-01` ~ `AC-08` 全项 PASS（`logs/workbench-anchor.log`） |
| Batch 1 交互 E2E 回归 | `E2E_WEB_PORT=47243 E2E_MOCK_PORT=48089 npx playwright test tests/e2e/12-interaction-batch1.spec.mjs --project=desktop` | **PASS（8/8，23.9s）** | `A01`/`A05` PC+Mobile 亮暗全过（`logs/e2e-batch1.log`） |
| Batch 3 + Batch 2 P2 回归 | `BASE_URL=http://127.0.0.1:47241 node verify-batch3-acs.mjs` | **PASS（34/34）** | `AC-B3-01`~`03` 及 `Batch2-P2-1/2` 全项零回归（`logs/verify-batch3-acs.log`） |

---

## 6. `/tool/build` 后端菜单清理处理结果确认

经在当前仓库全量复查确认（核查范围覆盖 `pnkx-ui/src`、`pnkx-admin` Java 源码与 `pnkx-admin/pnkx-admin/src/main/resources/db/migration/` 全部 Flyway 迁移脚本）：

1. **仓库源码与迁移脚本现状**：前端 `pnkx-ui/src/views/tool/build/` 目录已不存在；全仓检索 `tool/build`、`build/index`、`表单构建`、`tool:build` 均为 **0 命中**，无任何代码或 SQL 残留。
2. **运行库 `sys_menu` 清理状态**：遵循不从前端开发工作区直接写共享运行库的规范，目前**尚未在任何共享运行库中自动执行** `sys_menu` 变更；Batch 2 自测报告第 5.2 节已提供按仓库 `V1.2.5__remove_nas_entries.sql` 规范编写的**只读核查 → 幂等软禁用（`visible='1', status='1'`）→ 可回滚 SQL**。
3. **收口结论**：`/tool/build` 已从 Batch 4 页面改造清单移出并归入「待运维/DBA 审批执行软禁用 SQL」条目；如需随后端发版自动清理，可将 Batch 2 报告第 5.2 节的幂等软禁用 SQL 落盘为下一版本号的 Flyway 迁移脚本。

---

## 7. 改前 / 改后对照截图证据与视觉目检精修记录

- **持久证据目录**：`/Users/peihaoyu/.gemini/antigravity-cli/brain/4d91b633-a089-4a58-a0b6-98c8fc14ca8f/scratch/batch4-evidence/`
  - `before/`：**138 张**（基于 Batch 3 HEAD `089226c` 采集）
  - `after/`：**138 张**（基于最终修复代码采集，`diff <(ls before) <(ls after)` 为空，**1:1 完整对照**）
- **通过 `read_file` 亲自目检并当场根治的 5 项视觉与运行时缺陷**（均已重新构建、复跑全部门禁与重采 `after/` 截图并复检通过）：
  1. **PC `/tool/gen` 在 Vite ESM 下运行期白屏**：原源码第 200–201 行使用 CommonJS `require("highlight.js/lib/languages/javascript")` 与 `require("highlight.js/lib/languages/sql")` 触发 `ReferenceError` → 改为标准 ESM `import`，复检 1440/768 亮暗完整渲染。
  2. **PC `/system/log/ailog` 暗色模式底部筛选条刺眼白底**：`.filter-form` 使用 `var(--el-fill-color-extra-light)` 未适配 `[data-theme="dark"]` → 改为 `var(--pnkx-surface-muted)` + `var(--pnkx-border)`，复检暗色整体融合无白块。
  3. **PC `/system/log/operlog`、`/job/log`、`/system/log/logininfor` 表格「详细」链接按钮被旧样式刷成实心蓝块**：三页旧样式含 `::v-deep .el-button--primary { background: var(--color-primary); }` 覆盖了 Element Plus `link` 按钮 → 移除旧实心背景覆盖交由方向 C 全局按钮令牌接管，复检「详细」按钮清晰可读。
  4. **PC `/system/version` 768px 下「平台 / 强制更新」列标签末尾省略点**：`width="90"` / `width="92"` 偏窄 → 加宽至 `104px` / `106px`，复检胶囊完整无省略点。
  5. **PC `/tool/gen` 操作列第 5 个按钮「生成」右缘裁切**：5 个带图标按钮在 `236px` 内偏紧 → 调宽至 `300px`，复检 768/1440 下「预览 / 编辑 / 删除 / 同步 / 生成」5 按钮完整无裁切。

---

## 8. 已知边界与提交状态

1. **离线 Mock 验证边界**：Batch 4 对照截图与 40 项 AC 校验脚本基于本地确定性 Mock API 验证，覆盖 1440/768/390 三视口与亮/暗双主题；真库联调下的后端 Swagger/Druid 实景、真实密钥轮换与分页性能需在联调环境复核。
2. **本地提交状态**：全部代码修改与本自测报告均已分开提交在本地分支 `PhyQxx/pnkx-ui-theme-rollout-batch2`，未执行 `git push`、未合入 `dev-ui`/`main`、未改动 Batch 1 冻结分支。
