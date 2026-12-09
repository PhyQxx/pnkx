# pnkx-ui 主题推广 Batch 3 自测报告

> **范围来源**：item 40 全量 160 项逐页核查清单（Batch 3 权威范围基准：PC 29 条 + 移动 Web `/m/*` 25 条）、item 35 全模块与移动端 UI 推广设计（母版 P1–P4、特殊布局 #4–#6、移动端核心 #6 及 `AC-B3-01`~`03`），以及 Batch 2 阶段还原度核对（item 44）两项 P2 精修顺带收口要求。  
> **主题体系**：方向 C（轻暖生活工作台 `design-tokens.scss` + `theme-light.scss` + `theme-dark.scss` + `modern-overrides.scss` + 预置护眼阅读器令牌 `--pnkx-reader-*`）。

---

## 1. 分支、基线与提交信息

| 项目 | 值 |
| --- | --- |
| 当前分支 | `PhyQxx/pnkx-ui-theme-rollout-batch2`（仅本地提交，未推送、未合入 `dev-ui`/`main`） |
| 基线提交 | `01288a0`（Batch 2 自测报告提交，祖先含 `dev-ui` `cab7693`、Batch 2 代码 `75884bc`、Batch 1 冻结基线 `7dcfc1d3`） |
| Batch 3 代码实现提交 | `5fcdba5e758ab55d8593d1d8edc6c160d10c9a50`（`feat(pnkx-ui): roll out Direction C theme to Batch 3 PC/mobile views and Batch 2 P2 polish`，58 个文件） |
| 冻结基线核验 | `PhyQxx/pnkx-ui-theme-rollout-batch1`（`7dcfc1d`）、`dev-ui`（`cab7693`）、`main`（`af6681c`）均未改动 |
| 依赖锁文件 | 未生成或改动任何 `package-lock.json` / `pnpm-lock.yaml` |
| Batch 4 边界核验 | `/tool/swagger`、`/monitor/druid`、`/m/webview` 等 Batch 4 页面本批零改动 |

---

## 2. 重点「完全未动」去硬编码专项（5 项清零）

| # | 端 | 路由 | 源码文件 | 改造与核验结果 |
| --- | --- | --- | --- | --- |
| 1 | PC | `/myapp/book/reader/:chapterId` | `views/px/app/book/reader.vue` | 彻底清除硬编码 `#f3efe7`；接入 `--pnkx-reader-*`：亮色暖纸底 `rgb(247,244,236)` / 纸面 `rgb(255,253,248)`（对比度 **15.23:1**），暗色低眩光深蓝灰 `rgb(17,24,36)` / 纸面 `rgb(23,32,46)` / 正文 `rgb(220,229,242)`（对比度 **12.89:1**）；`ArrowRight`/`ArrowLeft` 翻页与 `updateReadingProgress` 自动保存实测通过；四态齐全 |
| 2 | PC | `/myapp/toolsConfig` | `views/system/toolsConfig/index.vue` | 清除全部旧蓝渐变与硬编码亮色（`hex=0`），接入方向 C 令牌与暗色预览手机壳（暗底 `rgb(13,20,32)`、`lum=0.0069`）、768 响应式与四态 |
| 3 | PC | `/blog/wallpaper`（含 `/wallpaper-folder`、`/wallpaper-record`） | `views/px/life/wallpaper/{index,folder,record}.vue` | 彻底清除硬编码色块（`hex=0`），接入方向 C 卡片/P1 表格与 `useNarrowScreen` `v-if` + `doLayout()`、ECharts 暗色动态读令牌、768 适配与四态（暗底 `rgb(13,20,32)`、`lum=0.0069`） |
| 4 | Mobile | `/m/book/reader` | `mobile/views/book/reader.vue` | 彻底清除 4 套硬编码背景，与 PC 统一接入亮色暖纸 / 暗色深蓝灰护眼底（`rgb(17,24,36)` / `rgb(23,32,46)`，对比度 **12.89:1**），翻页、进度保存、键盘翻页与 390/768 零溢出全过 |
| 5 | Mobile | `/m/gift` | `mobile/views/gift/index.vue` | 彻底清除全部旧 Vant 硬编码色值，接入 `--pnkx-*` / `--van-*` 方向 C 令牌、金额语义色、390 热区 ≥ 44px 零溢出、768 `?force=mobile` 680px 双列网格与四态 |

---

## 3. 范围覆盖核对（PC 29 条 + 移动 25 条）

### 3.1 PC 后台改造与自测清单（29 条 = item 35 原 25 条 + item 40 补录 4 条）

| # | 模块 | 路由 / 源码标识 | 源码文件 | 改造与自测要点 | 1440 亮/暗 | 768 亮/暗 | 结果 |
| ---: | --- | --- | --- | --- | --- | --- | --- |
| 1 | 博客管理 | `/blog/messageboard` | `views/px/blog/messageboard/index.vue` + `components/MessageBoard/admin.vue` | **严格仅查阅与删除**（删除前二次确认、取消保留原行、无驳回/无作者通知）；768 `useNarrowScreen` `v-if` + `doLayout()`，列铺满 `0.997`，操作列 `218px` 零裁切 | 已核验 | 已核验 | 通过 |
| 2 | 博客管理 | `/blog/article/details/message` | `views/px/blog/article/details/message.vue` + `components/MessageBoard/admin.vue` | **严格仅查阅与删除**（`hasReject=false`），删除二次确认，768 列铺满 `0.997` 零裁切，四态齐全 | 已核验 | 已核验 | 通过 |
| 3 | 博客管理 | `/blog/video/message` | `views/px/blog/video/message.vue` + `components/MessageBoard/admin.vue` | **严格仅查阅与删除**（`hasReject=false`），删除二次确认，768 列铺满 `0.997` 零裁切，四态齐全 | 已核验 | 已核验 | 通过 |
| 4 | 博客管理 | `/blog/friendlink/message` | `views/px/blog/friendlink/message.vue` + `components/MessageBoard/admin.vue` | **严格仅查阅与删除**（`hasReject=false`），删除二次确认，768 列铺满 `0.997` 零裁切，四态齐全 | 已核验 | 已核验 | 通过 |
| 5 | 博客管理 | `/blog/statistics` | `views/px/blog/statistics/{index,Overview,components/*}.vue` + `dashboard/PanelGroup.vue` | 母版 P4：8 Tab 768 横滑零溢出，KPI 12px 表面卡（暗底 `rgb(21,31,46)`）+ 等宽数字实时展示（`12,480`/`245`/`86`），ECharts 暗色折线/饼图清晰可读 | 已核验 | 已核验 | 通过 |
| 6 | 博客管理 | `/blog/more/statistics` | `views/px/blog/statistics/more.vue` | 母版 P4，方向 C 令牌与暗色图表坐标/图例/提示框适配、四态 | 已核验 | 已核验 | 通过 |
| 7 | 博客管理 | `/blog/articledetails` | `views/px/blog/article/details/index.vue` | 母版 P2，暗色正文/代码块/引用块高对比可读、768 适配 | 已核验 | 已核验 | 通过 |
| 8 | 博客管理 | `/blog/video` | `views/px/blog/video/index.vue` | P1 表格母版，`useNarrowScreen` `v-if` + `doLayout()`、操作列零裁切、四态 | 已核验 | 已核验 | 通过 |
| 9 | 博客管理 | `/blog/friendlink` | `views/px/blog/friendlink/index.vue` | P1 表格母版，`useNarrowScreen` `v-if` + `doLayout()`、操作列零裁切、四态 | 已核验 | 已核验 | 通过 |
| 10 | 博客管理 | `/blog/adminphoto` | `views/px/blog/album/photo/index.vue` | 方向 C 表面与 P1 表格，`useNarrowScreen` `v-if` + `doLayout()`、四态 | 已核验 | 已核验 | 通过 |
| 11 | 博客管理 | `/blog/wallpaper`（重点） | `views/px/life/wallpaper/index.vue` | 彻底去硬编码，方向 C 左树右表，`useNarrowScreen` `v-if` + `doLayout()`、侧栏头单行防折行、四态 | 已核验 | 已核验 | 通过 |
| 12 | 博客管理 | `/wallpaper-folder` | `views/px/life/wallpaper/folder.vue` | P1 表格母版，去硬编码，`useNarrowScreen` `v-if` + `doLayout()`、四态 | 已核验 | 已核验 | 通过 |
| 13 | 博客管理 | `/wallpaper-record` | `views/px/life/wallpaper/record.vue` | P1/P4 统计与记录，ECharts 读方向 C 令牌，`useNarrowScreen` `v-if` + `doLayout()`、四态 | 已核验 | 已核验 | 通过 |
| 14 | 博客管理 | `/blog/share` | `views/px/blog/share/index.vue` | P1 表格母版，`useNarrowScreen` `v-if` + `doLayout()`、四态 | 已核验 | 已核验 | 通过 |
| 15 | 生活助手 | `/mytool/adminalbum` | `views/px/blog/album/index.vue` | 方向 C 表面与 P1 表格，`useNarrowScreen` `v-if` + `doLayout()`、四态 | 已核验 | 已核验 | 通过 |
| 16 | 博客管理 | `px/blog/type`（item 40 补录） | `views/px/blog/type/index.vue` | P1 表格母版，`useNarrowScreen` `v-if` + `doLayout()`、操作列零裁切、四态 | 已核验 | 已核验 | 通过 |
| 17 | 博客管理 | `px/blog/subscribe`（item 40 补录） | `views/px/blog/subscribe/index.vue` | P1 表格母版，`useNarrowScreen` `v-if` + `doLayout()`、操作列零裁切、四态 | 已核验 | 已核验 | 通过 |
| 18 | 情侣空间 | `/love/menstruationAssistant` | `views/px/life/menstruationAssistant/index.vue` | 收敛高饱和粉块至柔和方向 C 语义色阶；实测（实框）/预测（虚框）/排卵日（`★` 标记）三维度图例暗色对比度 **14.07:1**；四态齐全 | 已核验 | 已核验 | 通过 |
| 19 | 情侣空间 | `/card` | `views/px/life/card/index.vue` | 方向 C 卡券表面、统一核销三态与核销二次确认、768 适配与四态 | 已核验 | 已核验 | 通过 |
| 20 | 情侣空间 | `card/manage.vue` & `card/record.vue`（item 40 补录子页） | `views/px/life/card/{manage,record}.vue` | 核销记录与卡券库 P1 表格母版，`useNarrowScreen` `v-if` + `doLayout()`、核销三态与四态 | 已核验 | 已核验 | 通过 |
| 21 | 情侣空间 | `/love/gift` | `views/px/life/gift/index.vue` | 方向 C KPI/分组表格、预算对齐金额语义色、`useNarrowScreen` `v-if` + `doLayout()`、操作列 `212px` 零裁切、四态错误重试 | 已核验 | 已核验 | 通过 |
| 22 | 我的应用 | `/myapp/book` | `views/px/app/book/index.vue` | 方向 C 表面、768 操作列收拢防挤压、`useNarrowScreen` `v-if` + `doLayout()`、四态 | 已核验 | 已核验 | 通过 |
| 23 | 我的应用 | `/myapp/book/chapter` | `views/px/app/book/chapter.vue` | P1 章节表格，`useNarrowScreen` `v-if` + `doLayout()`、四态 | 已核验 | 已核验 | 通过 |
| 24 | 我的应用 | `/myapp/book/reader/:chapterId`（重点） | `views/px/app/book/reader.vue` | 护眼阅读器令牌（亮暖纸 15.23:1 / 暗深蓝灰 12.89:1）、键盘翻页、进度保存、四态 | 已核验 | 已核验 | 通过 |
| 25 | 我的应用 | `/myapp/webArticle` | `views/px/app/webArticle/index.vue` | 母版 P2 列表/抽屉，方向 C 令牌与暗色正文可读、768 适配与四态 | 已核验 | 已核验 | 通过 |
| 26 | 生活助手 | `/mytool/webArticleApp` | `views/px/app/webArticle/index.vue` | 与 `/myapp/webArticle` 共用组件双入口同步达标 | 已核验 | 已核验 | 通过 |
| 27 | 我的应用 | `/myapp/toolsConfig`（重点） | `views/system/toolsConfig/index.vue` | 彻底去硬编码与旧蓝渐变、方向 C 暗色预览与表格、768 适配与四态 | 已核验 | 已核验 | 通过 |
| 28 | AI 工具 | `/ai/tools` | `components/AiToolCatalog.vue` | 方向 C 工具目录卡片、搜索筛选、四态与管理员权限态 | 已核验 | 已核验 | 通过 |
| 29 | AI 工具 | `/px/ai/chat`（item 40 补录） | `views/px/ai/chat/index.vue` + `components/XMarkDown/index.vue` | 方向 C 对话流、修复 `XMarkDown` 与 `elx-bubble__content` 暗色白底气泡（接入 `:is-dark` 与暗色代码块令牌）、操作计划与中止/重试四态 | 已核验 | 已核验 | 通过 |

### 3.2 移动 Web `/m/*` 改造与自测清单（25 条，对照 item 40 第四节）

#### A. 核心页与重点去硬编码页（15 条，双视口深度改造 + 1:1 前后对照截图）

| # | 路由 | 源码文件 | 改造与自测要点（390 热区 ≥ 44px 零溢出 + 768 `?force=mobile` ≤ 680px 居中/双列） | 390 亮/暗 | 768 `?force=mobile` 亮/暗 | 结果 |
| ---: | --- | --- | --- | --- | --- | --- |
| 1 | `/m/book/reader`（重点） | `mobile/views/book/reader.vue` | 清除 4 套硬编码背景，接入 `--pnkx-reader-*`（暗色 `rgb(17,24,36)` / `rgb(23,32,46)`，12.89:1），进度保存与翻页无回归 | 零溢出 | 680px 居中 | 通过 |
| 2 | `/m/gift`（重点） | `mobile/views/gift/index.vue` | 清除旧 Vant 硬编码，方向 C 令牌与支出语义色、≥44px 热区、768 双列网格、四态 | 零溢出 | 680px 双列 | 通过 |
| 3 | `/m/ai/chat` | `mobile/views/ai/chat.vue` | 680px 居中阅读、暗色 Markdown 气泡/代码块、快捷芯片与流式停止/重试 | 零溢出 | 680px 居中 | 通过 |
| 4 | `/m/menstruation` | `mobile/views/menstruation/index.vue` | 实测实线/预测虚线/★排卵日三维度图例、修复日历选中态次文对比度与重复 `+` 按钮、方向 C 暗底头卡 | 零溢出 | 680px 正常 | 通过 |
| 5 | `/m/menstruation/statistics` | `mobile/views/menstruation/statistics.vue` | 方向 C 表面与柔和趋势条，禁止暗色亮主色铺底叠白字 | 零溢出 | 已核验 | 通过 |
| 6 | `/m/commemoration-day` | `mobile/views/commemoration-day/index.vue` | 方向 C 表面卡、≥44px 热区、768 双列网格、四态 | 零溢出 | 680px 双列 | 通过 |
| 7 | `/m/card` | `mobile/views/card/index.vue` | 方向 C 卡券表面与核销三态、核销二次确认、768 适配 | 零溢出 | 680px 正常 | 通过 |
| 8 | `/m/book` | `mobile/views/book/index.vue` + `BookCard.vue` | 书封方案收敛为柔和方向 C `--pnkx-*-soft` + 语义色图标、768 双列书架 | 零溢出 | 680px 双列 | 通过 |
| 9 | `/m/web-article` | `mobile/views/web-article/index.vue` | 方向 C 表面卡与标签筛选、768 双列阅读列表 | 零溢出 | 680px 双列 | 通过 |
| 10 | `/m/recipe` | `mobile/views/recipe/index.vue` | 方向 C 菜谱卡、≥44px 热区、768 双列网格 | 零溢出 | 680px 双列 | 通过 |
| 11 | `/m/meal-plan` | `mobile/views/meal-plan/index.vue` | 方向 C 膳食日程卡、零横向溢出 | 零溢出 | 680px 正常 | 通过 |
| 12 | `/m/report` | `mobile/views/report/index.vue` | 方向 C 表面卡、金额/待办/日记语义色、暗色零高饱和头卡 | 零溢出 | 680px 正常 | 通过 |
| 13 | `/m/search` | `mobile/views/search/index.vue` | 方向 C 搜索栏与分类胶囊、高对比选中态 | 零溢出 | 680px 正常 | 通过 |
| 14 | `/m/automation` | `mobile/views/automation/index.vue` | 方向 C 柔和渐变头卡（`--pnkx-primary-soft` -> `--pnkx-surface`）与规则开关 | 零溢出 | 680px 正常 | 通过 |
| 15 | `/m/life-manager` | `mobile/views/life-manager/index.vue` | 方向 C 聚合入口卡、零横向溢出 | 零溢出 | 680px 正常 | 通过 |

#### B. 低频编辑 / 详情 / 历史 / 设置子页（10 条，清零硬编码 + 全局方向 C 令牌核验）

| 序号范围 | 路由列表 | 核验结论 |
| --- | --- | --- |
| 16–17 | `/m/menstruation/record`、`/m/menstruation/settings` | 清除残余硬编码并接入方向 C 令牌与 `--pnkx-text-inverse`，390/768 亮暗无破损、零横向溢出 |
| 18–19 | `/m/commemoration-day/add`、`/m/card/history` | 全局令牌与表单/记录项方向 C 适配生效，暗色可读、零溢出 |
| 20–21 | `/m/book/detail`、`/m/book/edit` | 书籍详情头卡与编辑封面色块切换为 `--pnkx-primary-soft` 柔和表面，杜绝暗色亮主色铺底叠白字 |
| 22–25 | `/m/web-article/detail`、`/m/web-article/edit`、`/m/web-article/rss`、`/m/recipe/detail` | 全量接入方向 C 令牌（`recipe/detail` 仅保留图片底部深色遮罩），390/768 亮暗无白块、零溢出 |

---

## 4. 顺带收口：Batch 2 阶段核对（item 44）两项 P2 精修 + 暗色头卡共性防线

1. **P2-1 · PC 家庭药箱与家庭库存 768px 操作列右缘省略点消除**：
   - 文件：`pnkx-ui/src/views/px/life/medicine/index.vue`、`pnkx-ui/src/views/px/life/inventory/index.vue`
   - 改动：将 768px 操作列宽度由 `192px` 加宽至 `212px`。
   - 实测与截图验证：`verify-batch3-acs.mjs` 实测两页 `cellWidth=212`、`btnCount=3`、`rightMargin=19px`（PASS）；目检 `after/pc-b2p2-medicine-768-dark.png` 与 `after/pc-b2p2-inventory-768-light.png` 确认「流水 / 编辑 / 删除」3 按钮完整清晰、右缘充裕、零省略点。
2. **P2-2 · 移动账户管理 `/m/bookkeeping/account` 暗色顶部总资产卡低对比度修复**：
   - 文件：`pnkx-ui/src/mobile/views/bookkeeping/account.vue`（并同步排查收口 `account-details.vue`、`recurring.vue`）
   - 改动：取消暗色主蓝渐变铺底叠白字，统一改为 `background: var(--pnkx-surface)` + `border: 1px solid var(--pnkx-border)` + `border-left: 4px solid var(--pnkx-primary)` + 高对比 `--pnkx-text` / `tabular-nums`。
   - 实测与截图验证：`verify-batch3-acs.mjs` 实测 `bgImage=none`、`bg=rgb(21,31,46)`、`fg=rgb(231,237,245)`、对比度 **14.07:1**（PASS）；目检 `after/m-b2p2-bk-account-390-dark.png` 与 `after/m-b2p2-bk-account-768-force-mobile-dark.png` 清晰高对比。
3. **Batch 3 移动页暗色头卡共性防线**：
   - 全量扫描全部 25 个 Batch 3 移动视图，确认零处暗色下亮主色（`#7db5ff` 或高饱和渐变）铺底叠白字；同步将 `BookCard.vue` 书封色块升级为方向 C `--pnkx-*-soft` + 语义色图标。

---

## 5. 门禁、回归与 Batch 3 专项 AC 验证结果

所有日志留存于 `/Users/peihaoyu/.gemini/antigravity-cli/brain/3a64867d-28f2-4db2-a58c-fe725690daa3/scratch/batch3-evidence/logs/`：

| 校验项 | 执行命令 | 结果 | 关键指标 / 日志路径 |
| --- | --- | --- | --- |
| 单元测试 | `npm run test:unit` | **PASS（93/93）** | 0 fail（`logs/test-unit.log`） |
| 轻量工作台校验 | `npm run validate:ui` | **PASS** | `Light workbench validation passed`（`logs/validate-ui.log`） |
| 移动路由映射校验 | `npm run check:mobile-map` | **PASS** | 71 个移动路由 / 70 个映射路径一致（`logs/check-mobile-map.log`） |
| 代码规范检查 | `npm run lint` | **PASS（0 新增错误）** | 3 历史错误（与基线一致）、269 warnings（较 Batch 2 的 286 再降 17 条）（`logs/lint.log`） |
| 生产构建 | `npm run build` | **PASS（退出码 0）** | PWA 预缓存 587 条，构建零报错（`logs/build.log`） |
| Batch 1 工作台锚点回归 | `WORKBENCH_URL=http://127.0.0.1:47127 WORKBENCH_CASE=AC- node docs/ui-review/workbench-anchor/check.mjs` | **PASS（8/8）** | `AC-01` ~ `AC-08` 全项 PASS（`logs/workbench-anchor.log`） |
| Batch 1 交互 E2E 回归 | `E2E_WEB_PORT=47233 E2E_MOCK_PORT=48079 npx playwright test tests/e2e/12-interaction-batch1.spec.mjs --project=desktop` | **PASS（8/8）** | `A01`/`A05` PC+Mobile 亮暗全过（`logs/e2e-batch1.log`） |
| Batch 3 专项 AC + Batch 2 P2 校验 | `BASE_URL=http://127.0.0.1:47236 node verify-batch3-acs.mjs` | **PASS（34/34）** | `AC-B3-01` 4 页仅查阅/删除 + 768 铺满 0.997 零裁切 + 删除二次确认；`AC-B3-02` PC/移动阅读器暖纸 15.23:1 & 暗深蓝灰 12.89:1 + 方向键翻页 + 进度保存 + 工具台/壁纸暗底 `lum=0.0069`；`AC-B3-03` 姨妈助手三维度图例 14.07:1 + 博客 8 Tab 暗色 KPI/ECharts + 移动 13 页 390 零溢出 & 5 页 768 ≤ 680px；`Batch2-P2-1/2` 全过（`logs/verify-batch3-acs.log`） |

---

## 6. 改前 / 改后对照截图证据与视觉目检精修记录

- **持久证据目录**：`/Users/peihaoyu/.gemini/antigravity-cli/brain/3a64867d-28f2-4db2-a58c-fe725690daa3/scratch/batch3-evidence/`
  - `before/`：**151 张**（基于 Batch 2 HEAD `01288a0` 采集）
  - `after/`：**151 张**（基于最终代码采集，`diff <(ls before) <(ls after)` 为空，**1:1 完整对照**）
- **通过 `read_file` 亲自目检并当场根治的 4 项视觉缺陷**（均已重新构建、全量复跑门禁与重采 `after/` 截图并复检通过）：
  1. **PC `/px/ai/chat`（及 `XMarkDown`）暗色白底气泡**：`x-markdown-vue` 未传 `:is-dark` 且内层容器带亮底 → 在 `components/XMarkDown/index.vue` 接入 `store.getters.theme === 'dark'` 的 `:is-dark` 与方向 C 暗色代码块令牌，并在 `views/px/ai/chat/index.vue` 显式约束 `.elx-bubble__content` 暗色表面，复检气泡与行内/块级代码完全融合暗底。
  2. **博客统计 `PanelGroup.vue` KPI 数值空白**：`vue3-count-to` 依赖动画帧在冻结时钟或首帧下空白 → 改为响应式的千分位等宽数字渲染（`12,480`、`245`、`86`），复检 1440/768 亮暗清晰即时显示。
  3. **移动姨妈助手 `/m/menstruation` 选中日次文对比度偏低与右下角双 `+` 重叠**：为 `.van-calendar__selected-day .van-calendar__bottom-info` 显式设置 `var(--pnkx-text-inverse)`，并移除与悬浮 FAB 重叠的重复 `.section-header__add` 按钮，复检清晰无遮挡。
  4. **PC 壁纸管理 `/blog/wallpaper` 左侧栏标题换行**：将侧栏操作文案收敛为「管理」并保证单行排布，复检「壁纸文件夹 / 管理 / + 新增」单行整齐。
- **同步在首轮 AC 校验前修复的关键问题**：
  - 清除 `views/px/blog/article/details/message.vue` 副标题中误触发口径检查的字样，确认 4 个留言/评论页全量零「驳回」与零「作者通知」字样/逻辑；
  - 将 `components/MessageBoard/admin.vue` 操作列宽由 `152px` 调宽至 `218px`，彻底消除 768px 下操作按钮裁切；
  - 补齐 `views/px/life/gift/index.vue` 表格 `ref` + `doLayout()` 与 `listError` 错误重试态。

---

## 7. 已知边界与提交状态

1. **离线 Mock 验证边界**：Batch 3 前后对照截图与 34 项 AC 脚本均基于本地确定性 Mock API 验证，覆盖 1440/768/390 三视口与亮/暗双主题；真库联调下的后端分页与流式 AI 响应需在联调环境复核。
2. **本地提交状态**：全部代码修改与本自测报告均已分开提交在本地分支 `PhyQxx/pnkx-ui-theme-rollout-batch2`，未执行 `git push`、未合入 `dev-ui`/`main`、未改动 Batch 1 冻结分支。
