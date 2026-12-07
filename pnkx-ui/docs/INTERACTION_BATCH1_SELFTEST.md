# pnkx-ui 第一批交互修复开发自测

## 版本与范围

- 工作区 `/Users/peihaoyu/orca/workspaces/code/pnkx-ui-interaction-fixes`，本地分支 `PhyQxx/pnkx-ui-interaction-fixes`。
- 基线 `2a22669d0a767ba6f433e54119bd4bd5a273bceb`。开始时工作区 HEAD 与本机 `refs/heads/main` 一致。
- 共享金额令牌提交 `07c64d27a56dc5bb345409888e83dcffd0b5c194`，页面实现提交 `b6311760adf575e2a7fafff1c4969c3942d99a5a`。自测文档和 Playwright 断言随单独的提交交付。
- 来源为产品经理交接 `msg_e95d07c7d41e`、Orca item 25 v4 和 item 24 e185 的《01-pnkx-ui-PC与移动Web现状审计》《03-pnkx-ui双端优化清单》。金额取 item 26 的方向 C v1 前景语义，其 02 附件与 e185 的 02 一致，SHA-256 为 `3be0dde3d5037951f56c1470b5d1fc9d858e332350951bd45dcca2e774e0ce2c`。开发跟踪为 item 27。正式需求修订号未发布，使用上述来源的组合标识追溯。
- 修订后的 A02 对应后台文章列表和留言审核的分页。核对旧 B08 实际入口为 `pnkx-client/src/pages/index.vue` 的「查看更多」与 `handleNextPage`。在 `pnkx-ui/src/views/px/blog/article/index.vue` 和 `pnkx-ui/src/views/px/blog/message/index.vue` 均为 `pagination`，未发现等效入口。`/m/web-article` 的 `src/mobile/views/web-article/index.vue` 管理网页收藏，属于另一业务。博客前台、uniapp 和仪表盘锚点视觉实现排除。

## 复现

使用 Node.js 22.22.3、npm 10.9.8 和项目 Playwright 1.61.1 的 Chromium。仓库的 Playwright 配置启动 Vite 和本机 mock server，测试夹具阻止外部请求，测试数据、登录态、动态菜单和业务提交均为模拟。PC 从 1440×900 起步并抽查 768×900，移动首页从 390×844 起步并将移动形态固定到 768×900 做布局抽查。测试路由中的 `/blog/message` 和 `/mytool/bookkeeping` 由隔离环境的动态菜单提供。

从仓库根目录运行。依赖和 Chromium 已准备好时可跳过安装命令。

```sh
pnkx_fix=$(pwd)
pnkx_baseline=$(mktemp -d /tmp/pnkx-interaction-baseline.XXXXXX)
git archive 2a22669d0a767ba6f433e54119bd4bd5a273bceb pnkx-ui | tar -x -C "$pnkx_baseline"
cp pnkx-ui/tests/e2e/12-interaction-batch1.spec.mjs "$pnkx_baseline/pnkx-ui/tests/e2e/"
cd "$pnkx_fix/pnkx-ui"
npm install --no-package-lock
npx playwright install chromium
E2E_WEB_PORT=45173 E2E_MOCK_PORT=45068 npm run test:e2e -- 12-interaction-batch1 --project=desktop --workers=1 --reporter=list
cd "$pnkx_baseline/pnkx-ui"
npm install --no-package-lock
PNKX_INTERACTION_BASELINE=1 E2E_WEB_PORT=45174 E2E_MOCK_PORT=45069 npm run test:e2e -- 12-interaction-batch1 --project=desktop --workers=1 --reporter=list
```

两次均执行 8 个用例。基线 8 个通过（26.3 秒）表示观测与基线缺陷断言一致，修复版 8 个通过（30.3 秒）表示恢复及语义断言通过。可复核断言见 [Playwright 用例](../tests/e2e/12-interaction-batch1.spec.mjs)。每次运行将测量打印到终端，将截图保存于各自 `pnkx-ui/node_modules/.cache/pw-test-results/`。测试初始化的菜单和样本覆盖了本轮所需的最小数据。填充 Cherry 正文时经页面内 CodeMirror API 建立确定的选区和撤销记录，发布、重置、确认与列表重试使用真实按钮交互。

| 验收 | 路由及确定性条件 | 基线观测 | 修复观测 |
| --- | --- | --- | --- |
| A01 / AC-01 | `/blog/articleedit` 和 `/blog/articleedit?id=501`。标题「交互自测标题」、正文「自测正文可重试」、类型 tech、公开、测试标签和备注。拦截 `POST /admin/article` 或 `PUT /admin/article` 首次网络中止，第二次业务码 200。 | 重置无确认并直接清空。发布失败有全局连接错误，遮罩持续显示，编辑器卸载，无法在原页重发。 | 取消重置保留内容和草稿，确认清空输入和本地草稿。编辑重置后重新填写仍向原 ID 501 发 PUT。失败解除遮罩，保留标题、备注、编辑器实例、正文、选区和撤销记录。相同有效载荷重试成功并返回列表。 |
| A02 / AC-02 | `/blog/articlemanager`、`/blog/message`。文章 501、留言 705，筛选值「保留筛选」、总数 40、每页 10 条。加载第 2 页后请求第 3 页，中止 `GET /admin/article/listArticleNotContent` 或 `GET /admin/message/getMessageExamine`。重试时文章返回 JSON 业务 403，留言返回 HTTP 403，再返回 200。 | 网络失败后的旧行和筛选仍在，遮罩持续且无重试入口。403 仅有全局提示，遮罩持续。HTTP 403 原本显示通用接口异常。 | 网络失败和权限不足分别展示可见提示并撤遮罩。保留筛选、旧行、每页数量和请求的第 3 页，提示当前仍显示上次成功记录。403 时禁用旧行受限动作，恢复后重试使用相同查询。首屏 403 可重试且不呈现零匹配，成功空响应显示「暂无数据」。 |
| A02 审核写入 | 对留言 705 执行「查阅」，拦截 `PUT /admin/message/updateMessage`，首次 JSON 403，第二次 200，之后列表返回已查阅。 | 原列表失败复现见上一行。基线独立审核写入未执行。 | 确认包含作者和目标状态，403 后仍显示原状态，提示没有权限。权限恢复后再次操作，两次请求均为 `{ id: 705, state: '1' }`，更新后留在第 3 页并保持筛选。 |
| A05 / AC-05 | PC `/index`、`/mytool/bookkeeping` 的详情与「图表统计」，移动 `/m/home`、`/m/bookkeeping/record-add?recordId=801…804`、`/m/bookkeeping/statistics`。列表和详情使用 IDs 801–804，收入 120.50、支出 42.00、零支出、无分类对象的转账 75.00。统计 `POST /bookkeeping/statistics/getLineChart` 由同组收支切换到零月份。 | PC 首页收入红与支出绿，统计相反，两个主题复用同一静态色值。详情零值为 `-0`，转账呈 `-75`。移动统计金额统一白色，移动首页和记录详情表达不一致。 | 两个主题的计算前景通过断言。收入 `＋¥120.50`、支出 `−¥42.00`、零 `¥0.00`、转账 `¥75.00`。标签和正负号共同表达类型，零月份汇总中性，转账保留类型及关联账户，不计入样本收支。 |

共用 `--pnkx-amount-income`、`--pnkx-amount-expense`、`--pnkx-amount-neutral`，并沿用 `data-theme`。亮色依次为 `#166534`、`#B91C1C`、`#526176`，暗色依次为 `#62D49A`、`#FF8F96`、`#A8B5C7`。方向 C 文字语义为收入绿、支出红，零、转账和调整余额用中性色。未知金额为 `—`。基于主题主卡面和弱卡面计算，亮色对比度最低为 6.14:1，暗色最低为 6.84:1。调整余额和未知值为格式助手的分支，未放入本轮浏览器样本。

## 768px 抽查

以下数值来自两端同一视口的截图和几何记录。PC 截图等待侧栏收起。

| 页面 | 基线与修复对照 |
| --- | --- |
| 文章新建、编辑 | 两版表单容器宽 768px，内部 `scrollWidth` 均 1202px。标题输入受挤压，标签和状态控件向右裁切，属于两版都存在的横向布局问题。基线失败后正文区域只剩 32px，修复后正文区域为 608px，正文编辑和发布、重置按钮仍可见。 |
| 文章列表、留言审核 | 两版表格外框宽分别为 720px、736px，筛选换行，分页仍在视口内。留言列较多，右侧操作需表格内横向滚动。基线截图仍有遮罩，修复截图为重试成功后并保持第 3 页。 |
| PC 首页、账单详情、统计 | 两版首页账单卡宽 443px，仍处于双栏状态且表格列紧凑。详情分栏仍在，侧栏记录账户和时间有截断或换行，详情主金额可见。统计汇总区域宽 688px，亮暗两版皆在视口内。 |
| 移动 Web 首页、账单详情、统计 | 固定移动形态后首页账单卡和统计图外框均宽 744px，明细金额容器宽 718px，统计摘要宽 736px。两版文档宽 768px，修复后金额、转账文案及收支标签可见。 |

## 首轮既有回归与验收注意

| 命令（在 `pnkx-ui/`） | 实测结果 |
| --- | --- |
| `npm run test:unit` | Node 22.22.3 无法把脚本中的 `tests/unit/` 作为测试目录解析，报 `MODULE_NOT_FOUND`。 |
| `node --test tests/unit/**/*.test.mjs`（zsh 展开） | 枚举执行全部 15 个既有单测文件。基线与修复版均 93 项，91 通过，2 失败。失败均为 `route-map.test.mjs` 的 `resolvePcTarget` 精确命中和未知路径剥尾，期望 `/px/life/todo`，实际 `/mytool/todo`。 |
| `npm run build` | 修复版退出 0，Vite 44.01 秒完成，PWA 预缓存 527 项。构建报告 Sass 弃用、旧 Vue 深度选择器、已有 `eval`、混合导入及大分包警告。 |
| `git diff --check` | 通过。 |

本机保留实测日志 `/tmp/pnkx-a01-a02-a05.n38NWf/` 下的 `e2e-baseline-evidence.log`、`e2e-fixed-evidence.log`、`unit-baseline.log`、`unit-fixed-final.log`、`unit.log` 和 `build-final.log`。截图及构建产物留在本机，随仓库提交的是可执行断言及本报告。独立验收请核对待测 HEAD、三项断言与 768px 已知布局。真实权限配置、登录过期后回跳、真实 API 写入、真机和项目其他 E2E 未执行。

## 全量单测补测

产品新增的全量单测要求已通过。独立测试维护提交为 `2338ac4c9284118ddb3d58c74eb12c05cad02083`，相对于首轮交付 `3e0a84c5953e6ee68c5d0eebb8dae0b3d8e20a5b`，功能源码和首轮浏览器断言的 Git 差异均为空。既有单测保留 93 个用例及原断言语义，当前通过 93 个。

历史提交 `c93f4fb3040443a0b3640319aeadc24943d8257e` 明确将移动端回 PC 的目标统一为后端实际注册路径，其中 `/m/todo` 和 `/m/todo/edit` 从 `/px/life/todo` 改为 `/mytool/todo`。[当前路由映射](../src/mobile/router/map.js)沿用这个目标，后端 `GlobalSearchService` 和 `CalendarAggregateServiceImpl` 也生成 `/mytool/todo`。早期 E2E 的模拟菜单和测试计划沿用旧路径，可用于兼容旧菜单的测试。

在隔离 Chromium 中，按上述路径模拟 `GET /getRouters` 返回父菜单 `/mytool` 和子菜单 `todo`，子菜单组件标识为 `px/life/todo/index`。实测 PC 从 `/m/todo` 冷启动进入 `/mytool/todo` 并渲染「迁移待办样本」。Vue Router 的 `getRoutes()` 返回 `{ path: '/mytool/todo', name: 'Todo', viewPath: 'px/life/todo/index' }`。本机 `main` 基线与当前工作区的浏览器结果一致。

`resolvePcTarget` 的单测仍分别断言 `/m/todo` 精确命中、`/m/todo/unknown-sub` 剥尾命中和完全未知路径回落 `/index`。前两条的期望值校准到 `/mytool/todo`，完全未知路径断言保留。浏览器直接访问未注册的 `/m/todo/unknown-sub` 时，两版均匹配通配重定向 `/:pathMatch(.*)*` 并进入 `/404`，发生在设备守卫应用映射之前。这是额外观察到的既有浏览器边界，单测的剥尾断言覆盖映射函数，业务路由沿用原实现。

Node.js 22.22.3 下原入口把 `tests/unit/` 当成待执行的路径，报 `MODULE_NOT_FOUND`。现在 npm 先进入 `tests/unit`，再由 Node 自带发现机制递归执行该目录中的测试。93 个用例的名称与顺序逐一比对一致。

| 实测命令（在 `pnkx-ui/`） | 结果 |
| --- | --- |
| `npm run test:unit` | 退出 0，15 个文件，93 通过、0 失败、0 跳过。 |
| `npm --script-shell=/bin/sh run test:unit`、`npm --script-shell=/bin/bash run test:unit`、`npm --script-shell=/bin/zsh run test:unit` | 三次均 93 通过，0 失败。 |
| `npm run check:mobile-map` | 71 个移动路由及 70 个映射路径通过。 |
| 本地 `main` 的独立归档应用 `2338ac4c9284118ddb3d58c74eb12c05cad02083` 补丁后执行 `npm run test:unit` | 退出 0，93 通过，证明测试维护可独立复用。 |

日志保存在 `/tmp/pnkx-unit-maintenance.16f9vb/`。标准入口为 `unit-standard.log`，独立复用为 `unit-main-plus-maintenance.log`，原入口失败为 `unit-before-npm.log`，维护前的 91/93 为 `unit-before-discovery.log`，三个 shell 为 `unit-final-{sh,bash,zsh}.log`。浏览器注册和直访未知子路径证据为 `todo-route-{main,current}.log`，临时 Playwright 核对脚本为同目录 `todo-route-evidence.spec.mjs`。首轮生产构建和 A01、A02、A05 浏览器自测仍对应上文的功能版本和证据。

## 上游来源映射

以下元数据由产品交接和修订附件映射，供工程交接检查器核对范围。正式需求修订号以产品发布记录为准。

```json
{
  "project": "pnkx",
  "feature": "pnkx-ui-interaction-batch1",
  "stage": "requirements",
  "state": "ready",
  "requirement": {
    "path": "orca:item:25#msg_e95d07c7d41e",
    "revision": "item25-v4-msg_e95d07c7d41e-item24-e185"
  },
  "cases": ["AC-01", "AC-02", "AC-05"],
  "artifact": "pnkx-ui/docs/INTERACTION_BATCH1_SELFTEST.md"
}
```
