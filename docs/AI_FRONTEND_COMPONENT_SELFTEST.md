# AI 前端组件自测记录

日期：2026-12-09。版本：当前工作区未提交代码；未发布。需求入口：[AI 前端组件完善建议](AI_FRONTEND_COMPONENT_PLAN.md)。

## 已实现

- PC、移动 Web、悬浮助手复用 XSender 输入、模型/思考设置、消息 BubbleList、Markdown 消毒、复制、重新发送、等待状态和 ThoughtChain 业务进度。
- 请求取消真实传入 fetch；失败/停止恢复问题，保留部分回复；切换或卸载后不会把分片写进其他会话。确认请求不会被通用重试按钮重放，接收中断后提示查询计划结果。
- 原 operation-plan 事件、各端计划卡、草稿编辑与旧 pending 确认/取消流程保留。
- PC Conversations 日期分组、删除、滚动分页、更早消息加载和失败重试。会话分页接口兼容原无参调用；所有查询继续限定当前用户。
- 快捷任务依据服务端注册工具筛选，悬浮助手按来源页面优先排序。模型接口同时兼容 data 和 rows（当前服务端使用 rows）。

## 验证结果

| 检查 | 结果 | 范围或限制 |
| --- | --- | --- |
| 前端 Node 单测 `npm run test:unit` | 104/104 通过 | 包含任意分片位置的 SSE 文本、计划事件、工具进度事件，以及错误/非法事件隔离 |
| 原聊天 E2E `tests/e2e/07-ai.spec.mjs` | 6 通过 | 手机欢迎、流式 Markdown、计划卡、草稿字段编辑、确认/取消、历史恢复与计划面板；桌面同名用例按原配置跳过 |
| 新组件 E2E `tests/e2e/ai-components.spec.mjs` | 4 通过、2 按平台跳过 | 手机/PC/悬浮三处：真实进度、模型与思考参数、HTTP失败恢复、取消触发 requestfailed、重新发送、无横向溢出；PC另测分组/分页、较早消息、加载失败恢复、删除失败保留与成功切换 |
| 后端 Maven 相关测试 | 19 通过、11 跳过 | LifeAssistantAgentTest 6、AgentPlanToolsTest 4、AiAgentRoutingTest 6、AgentToolProgressTest 3；需要专用 MySQL 的 AgentPlanIntegrationTest 7、AiChatHistoryIntegrationTest 4 未配置环境而跳过 |
| 前端 `npm run build` | 通过 | 存量 Sass、chunk大小等警告仍存在 |
| 改动文件定向 ESLint | 无错误 | 少量日志及循环风格警告 |
| `npm run check:mobile-map` | 通过 | 71 个移动路由、70 个映射路径 |
| `npm run validate:ui` | 通过 | 主题结构检查 |
| `npm run verify` | 未通过 | 当前工作区 `pnkx-ui/src/views/index.vue` 有13个 no-undef，涉及 moreMenuOpen、moreMenuRef 等；该首页不属于本次修改，未覆盖并发工作 |
| `git diff --check` | 通过 | 无空白错误 |

E2E 使用独立端口 `E2E_WEB_PORT=4193 E2E_MOCK_PORT=8093`，请求由本地 mock 返回；真实模型、数据库和生产业务写入不在本轮浏览器验证范围。

后端命令：在 `pnkx-admin` 使用 JDK21，执行 `mvn -pl pnkx-admin -am test -Dtest=AgentToolProgressTest,LifeAssistantAgentTest,AgentPlanToolsTest,AgentPlanIntegrationTest,AiAgentRoutingTest,AiChatHistoryIntegrationTest -Dsurefire.failIfNoSpecifiedTests=false`。

## 界面证据

已查看 [手机](ui-review/ai-components/mobile.png)、[PC](ui-review/ai-components/desktop.png) 与 [悬浮助手](ui-review/ai-components/floating.png) 截图。截图展示失败恢复与重新发送状态；最终发送按钮字号随后显式固定为14px。

## 边界与待验收

- `tool-progress` 为服务端结构化事件，字段仅 `id/title/status`，目前覆盖 AgentScope 查询和草稿工具；旧 handler 不生成虚构步骤。
- 停止只取消浏览器请求/接收，不能撤销已执行操作，也不保证立即终止服务端正在运行的模型或工具。计划执行状态以服务端为准。
- 附件等待上传与识别后端；会话重命名没有业务接口，未开放；移动 Web 延续恢复最近会话及原新建行为，完整多会话列表本轮仍仅在 PC 提供。
- 需补专用 MySQL 集成验证、真实账号和模型联调、手机真机软键盘/中文输入法/安全区及复制权限验收。
- 共享工作区已有提醒中心、首页、公告及其他文档的并发变更，本次未提交或覆盖这些改动。


## 2026-12-09 · 悬浮助手样式优化

用户根据实际截图要求优化弹框。快捷任务原放在 Welcome 的横向 extra 区，旧样式又使用不匹配的 `.epx-*` 前缀，导致长文案横向溢出。本轮将欢迎、描述和快捷任务分开排布，用实际 `.elx-*` 类名实现两列自适应卡片。

- 弹框统一为最大460px宽、660px高，随视口缩小；采用项目主题色、轻边框与阴影，头部工具按钮及底部输入区重新整理。
- 新建/关闭改为带可访问名称的原生按钮；窄屏关闭后空壳不拦截页面点击。
- 低高度窗口欢迎区可独立纵向滚动，发送区保持可见；保留已有聊天与工具能力。
- 定向 ESLint 无错误，前端构建通过。悬浮助手功能回归1项与新增布局回归1项均通过；布局检查覆盖1440×900、390×844、320×560，无横向溢出，包含关闭后页面可操作检查。
- 已检查截图：[桌面欢迎区](ui-review/ai-components/assistant-welcome-1440.png)、[390窄屏](ui-review/ai-components/assistant-welcome-390.png)、[320小窗口](ui-review/ai-components/assistant-welcome-320.png)、[小窗口滚动后](ui-review/ai-components/assistant-welcome-short-scrolled.png)。本轮未提交或发布。


## 2026-12-09 · 下拉菜单被助手遮挡修复

助手固定容器z-index为9999，高于Element Plus默认弹层。已在AiAssistant局部使用ElConfigProvider将内部弹层起点设为10000，覆盖传送到body的模型菜单、工具目录及其他内部浮层，未改变全局配置。新增浏览器回归通过：模型菜单层级高于助手，选项中心命中测试确认未被遮挡，实际点击GLM-PHY成功；工具目录弹窗层级同样高于助手且可关闭。定向ESLint和diff检查通过。[下拉菜单截图](ui-review/ai-components/assistant-model-dropdown.png)。未提交或发布。
