# PNKX 生活工作台方向 C 开发自测

## 版本与范围

- 产品交接 `msg_12e6f97f5cbd`，产品跟踪 item 25，设计规格 item 26，开发跟踪 item 28。依据 item 24 e185 修订附件与仪表盘落地规格 v1。规格附件和 item 26 文件的 SHA-256 均为 `3be0dde3d5037951f56c1470b5d1fc9d858e332350951bd45dcca2e774e0ce2c`。
- 工作区 `/Users/peihaoyu/orca/workspaces/code/pnkx-ui-dashboard-anchor`，本地分支 `PhyQxx/pnkx-ui-dashboard-anchor`。
- 截图基线为规格指定的 `main@2a22669d0a767ba6f433e54119bd4bd5a273bceb`。锚点曾在共享金额 `07c64d27a56dc5bb345409888e83dcffd0b5c194` 上开发，整合前代码快照为 `13df9a6257dc0890f77cecdb2701a0d1dcdfceda`。
- 联验父链为交互修复 `5857ffc45cc532962378954c665bd2e5136e11e3`，其中交互功能提交为 `b6311760adf575e2a7fafff1c4969c3942d99a5a`。最终锚点代码提交为 `723b32f56e56230f6d244de25938ab9b7071868b`。验收脚本、报告及截图随其后的单独证据提交交付。

工作台保留交互链的记账类型与金额助手、账本详情和统计；首页统一使用方向 C 的账单摘要。账本原有记录页同时保留 A05 渲染和锚点的详情关闭、返回列表与只读入口。JSON 业务 403 和 HTTP 403 沿用交互链提供的判断。第一批交互自测继续支持原布局，并对方向 C 增加 3 笔摘要、旧格式转账与主题前景断言。[交互链原始报告](../../../pnkx-ui/docs/INTERACTION_BATCH1_SELFTEST.md)

## 逐项结果

| 用例 | 操作 | 实际结果 |
| --- | --- | --- |
| AC-01 | 模拟管理员以 1440×900、浅色打开 `/index`。核对主操作、卡片边界、排序与金额。 | 通过。主动作只有「新建文章」。待处理与账单位于左列首屏，日程、提醒、购物位于右列。先逾期与今日到期，再显示其他待处理，最多四条。账单显示收支总额与最近三笔，卡片随内容自然增长。 |
| AC-02 | 模拟 feature 返回开启、关闭和 HTTP 500。首次进入，显式切换，重新加载，再关闭能力。 | 通过。首次进入工作台且未写入偏好。开启后显式选择行动中心，刷新能恢复。关闭和读取失败时工作台可用，切换入口缺席，已保存的合法选择仍在。 |
| AC-03 | 模拟普通可写、只读、无菜单及 admin + common；在兼任管理员的账单请求返回业务 403 后撤销账本菜单。 | 通过。普通账号只请求可读的工作台卡接口，并按权限显示新建待办与完成。只读可打开详情，详情保留查看反馈，无保存按钮。无业务菜单时显示原因和个人设置。兼任管理员只有一套首页。403 后清除账单，移除「记一笔」，重新请求用户和菜单权限。 |
| AC-04 | 1024 检查标题与操作换行、可用宽度和网格。改到 768，分别用 Enter 打开、Escape 或遮罩关闭，再改回 1024。 | 通过。1024 常驻侧栏下内容仍够放两列，无横向溢出。768 仍为 `/index`，卡片单列，侧栏为抽屉。Escape 和点遮罩后菜单按钮重新获得焦点，桌面侧栏偏好保留。 |
| AC-05 | 筛选待办类型并滚动后进 ID 101；返回；详情中跨 767/768；书签直达待办详情；完成行；按清单 10 进入购物列表并返回。 | 通过。同账号同历史记录恢复筛选、实际滚动值和触发器焦点。可编辑待办在 767 映射至 `/m/todo/edit?id=101`，768 回原 PC 详情。直达详情返回父列表。完成后移除该条，焦点回待处理标题。购物返回恢复清单筛选；普通未修改的详情返回期间账单未重新请求。 |
| AC-06 | 分别挂起五张卡的首个业务请求。加载后逐卡模拟挂起刷新、HTTP 500、重试成功空响应和 HTTP 403。 | 通过。首访各卡独立显示骨架。临时失败保留记录并显示上次更新时间，可原卡重试。零记录按卡展示，账单成功空列表的两个汇总为 `¥0.00`。故障期间其他卡仍可操作。403 显示权限原因，并去除受影响卡的入口。 |
| AC-07 | 改亮色与暗色；用 Shift+Tab 聚焦，Enter 激活主操作；按 125% 与 150% 对 1440 宽屏所对应的 CSS 宽度测试；在 768 滚至购物。 | 通过 CSS 视口与键盘回归。暗色收支同时有标签和方向符号，A05 联验断言两主题的实际颜色值。键盘焦点为 2px，Enter 打开新建文章。1152、960 与 768 CSS px 无工作区横向溢出，购物入口可滚入视口。浏览器菜单实际缩放保留手工验证。 |
| AC-08 | 390×900 用受限菜单从 `/index` 与 `/m/home` 进入，点击底栏，再检查该宽度手动强制 PC。联验移动首页、明细和统计的亮暗语义。 | 通过。两条入口均进入已有 Vant 首页，底栏可以切去生活助手，无桌面工作台与管理员聚合请求。强制 PC 时保留 `/index`。移动 Web 亮暗用例分别通过，验证收入、支出、零值、旧格式转账和统计。 |

本次使用 Chromium、Playwright 1.61.1、Node 22.22.3 与 npm 10.9.8。测试通过本机 Vite 提供真实前端，拦截所有业务 HTTP 和 WebSocket，并使用模拟身份、菜单、时间和接口响应。读权限按下发菜单，锚点写入口按 `*:*:*` 或相应按钮权限，领域数据范围仍由服务端决定。用例模拟 `px:life:todo:add` 与 `px:life:todo:edit`，并用管理员通配权限走新建文章、记账和日记入口。真实角色所配置的生活模块按钮权限、后端数据域及权限回收仍需测试环境联验。

## 截图

两组均使用同一管理员夹具、浅色、传统视图、2026-12-07，视口从页首截取。使用同一组待办、留言、账单与购物数据，前后版本分别请求各自已有的摘要接口。基线的特殊提醒卡和新版未读提醒卡读取不同口径。

| CSS 视口 | 改造前 | 方向 C |
| --- | --- | --- |
| 1440 × 900 | [1440-before.png](1440-before.png) | [1440-after.png](1440-after.png) |
| 768 × 900 | [768-before.png](768-before.png) | [768-after.png](768-after.png) |

## 复现

从仓库根目录准备依赖和基线归档。下列端口仅在本机使用。

```sh
pnkx_anchor=$(pwd)
pnkx_anchor_main=$(mktemp -d /tmp/pnkx-anchor-main.XXXXXX)
git archive 2a22669d0a767ba6f433e54119bd4bd5a273bceb pnkx-ui | tar -x -C "$pnkx_anchor_main"
npm --prefix "$pnkx_anchor/pnkx-ui" install --no-package-lock
npm --prefix "$pnkx_anchor_main/pnkx-ui" install --no-package-lock
(cd "$pnkx_anchor/pnkx-ui" && npx playwright install chromium)
```

在两个终端中分别将目录变量设为上一步的值，再各自启动一项服务。业务请求由自测脚本接管，代理目标端口无需启动业务服务。

```sh
(cd "$pnkx_anchor_main/pnkx-ui" && E2E_MOCK_PROXY=http://127.0.0.1:47129 npm run dev -- --host 127.0.0.1 --port 47126 --strictPort)
(cd "$pnkx_anchor/pnkx-ui" && E2E_MOCK_PROXY=http://127.0.0.1:47129 npm run dev -- --host 127.0.0.1 --port 47127 --strictPort)
```

在仓库根目录运行锚点走查。脚本覆盖这四张截图。可用 `WORKBENCH_CASE=AC-05` 单跑验收项，或用 `WORKBENCH_CASE=1440` 仅刷新截图。

```sh
node docs/ui-review/workbench-anchor/check.mjs
cd pnkx-ui
npm run test:unit
npm run build
npm run check:mobile-map
E2E_WEB_PORT=47137 E2E_MOCK_PORT=47139 npm run test:e2e -- 10-pc-regression 12-interaction-batch1 --project=desktop --workers=1 --reporter=list
```

## 回归结果与剩余手工项

- 全量单测 93/93。采用交互父链已修复的标准入口。整合前的共享金额基线上原入口报告 `MODULE_NOT_FOUND`，显式展开原单测文件时 91/93，两条旧待办映射断言由交互链修复。
- 生产构建退出 0，用时 49.16 秒，PWA 生成 531 个预缓存条目。现有 Sass 弃用、旧 Vue 深度选择器、`eval` 与大分包警告仍可见。
- PC 回归及 A01、A02、A05 联验 14/14。移动路由校验通过 71 个移动路由和 70 个映射路径。
- 额外运行过全量 lint，初轮报告三个既有错误，分别在扫码、用药和旧版购物摘要组件。锚点改动文件未出现在该报告中。
- 手工未测项包括真实角色和数据域、真实会话过期及后端联调、Safari 或手机真机、浏览器菜单实际缩放和屏幕阅读器。文章编辑表单 768px 的既有横向裁切仍在联验日志中，属于交互链已记录的页面自身布局问题。
- 本机原始日志在 `/tmp/pnkx-dashboard-bfca62d70834/`，锚点为 `browser-final.log`，联验为 `integration.log`，全量单测为 `unit-final.log`，生产构建为 `build-final.log`，路由校验为 `mobile-map-final.log`。
