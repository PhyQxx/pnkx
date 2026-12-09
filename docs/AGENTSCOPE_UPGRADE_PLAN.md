# AgentScope 2.0.5 升级与能力接入方案

日期：2026-12-09。状态：A+B 与 C 首批已完成本地实现与针对性回归，尚未发布；D 为后续规划。

## 目标与范围

把当前模型客户端升级到 2.0.5，并通过可关闭的只读 Agent 支持跨模块查询。沿用数据库模型配置、现有业务服务、操作计划、用户确认与审计。首轮不开放模型直接写库，不引入 Shell、沙箱、子 Agent 或外部 MCP。

## A：基础修复与兼容升级

1. 服务端可信提示词单独作为 SYSTEM；历史按 USER/ASSISTANT 分开，限制数量与总长度，当前问题作为 USER。
2. 请求上下文显式携带身份、会话、请求编号、thinking 与截止时间，兼容现有调用入口。
3. 响应缓存启用 v2 命名空间；包括配置身份、端点/配置指纹、有效生成参数与消息角色；无身份跳过读写。实时工具查询不使用通用答案缓存。
4. 区分原始分块空闲、可见文本空闲与总预算；降级共享剩余预算，已经输出后不得切换模型。
5. 使用 agentscope-core 与 agentscope-extensions-model-openai 2.0.5，调整模型 import；核验 BOM 管理后的 Reactor/Jackson/OkHttp 版本。不得仅为消除依赖告警盲目整体升级。
6. 验证真实 HTTP/SSE 请求、文本增量、推理块、DONE、错误、超时与取消，以及现有意图/降级测试。若依赖不能兼容，先解决兼容问题再开放 Agent。

## B：只读 Agent

新增 LifeAssistantAgent，接入 ReActAgent + Toolkit。服务端开关默认关闭，可按用户灰度；模型能力以实际端点配置和测试为准，不根据模型名推断。

| 工具 | 数据来源 | 限制 |
| --- | --- | --- |
| 生活搜索 | 现有跨模块搜索服务 | 权限沿用领域服务，限制查询和结果大小 |
| 预算查询 | 现有预算服务 | 只读，不暴露预算修改 |
| 消费统计 | 现有账单服务 | 限定日期/查询量，返回来源和统计口径 |
| 日历查询 | CalendarAggregateService | 最多 90 天，按天聚合，不声称准确时段冲突 |

工具返回结构化数据，不调用含 SSE 输出的 Handler。用户身份由服务端注入，不能由模型传入；领域服务必须在执行线程上获得正确身份。限制模型轮数、工具调用数、数据长度和总时间。首轮从普通对话/只读路径接入，已有写操作继续走原确认流程。

工具结果视为数据，不能提升为系统指令。前端只展示必要进度/最终结果，不暴露内部推理。出现错误时，仅在未输出且未执行副作用时允许回退旧流程。

## C：多步骤操作草稿（首批已实现）

开放 prepare_operation_plan / revise_operation_plan，仅生成与修订预览，继续使用 OperationPlanService 做归属、参数、事务、租约、幂等和补偿。确认和 execute 不注册为模型工具。待确认操作按 userId/sessionId/planId 存储，确认绑定计划版本；执行前重新授权。

## D：服务端多轮（后续）

展示历史与 AgentState 分别存储；现有 AiChatHistoryService 不能直接保存工具调用状态。服务端验证会话归属，以 RuntimeContext + AgentStateStore 保存工具消息和摘要，防止重复写入历史。多实例同会话使用共享并发控制。清除会话同时清理展示历史和执行状态。长期偏好需用户明确保存。

## 验收与发布

- A：角色/参数请求正确；缓存用户与模型配置隔离；超时预算有效；原有流程回归通过。
- B：跨模块组合查询确实调用多个只读工具；不能调用写操作或伪造用户；没有工具能力的模型/关闭开关时继续使用旧路径；错误与取消终止工作。
- 所有阶段保留开关，按用户/会话稳定分流。对比任务完成率、错误率、模型轮数、P95 耗时及成本。数据库变更采用向后兼容方式；本轮无需业务数据迁移。
- 预估：A 2–4 人日，B 3–5 人日，C/D 各 3–5 人日；为开发与验证估算，不作为完成证明。

## 实施记录

### 已实现

- AgentScope 统一为 2.0.5 core + OpenAI 扩展；life/chat 不再引用全量包。Spring Boot 仍为 3.3.5，实际 Reactor 3.6.11、Jackson 2.17.2、OkHttp 4.12.0。排除 core 的 okhttp-jvm 5.3.2，避免两份 okhttp3 类；AgentScope 使用默认 JDK HTTP 传输。本轮测试覆盖使用到的路径，不能视为框架全部 API 的兼容保证。
- SYSTEM、受限历史、当前 USER 分开；移除将昵称和客户端历史拼入系统指令的方式。AiRequestContext 显式携带身份/会话/thinking/总预算；旧同步 handler 暂以 ThreadLocal 桥接，在控制器 finally 清理。
- 响应缓存 v2 指纹纳入模型配置 ID、模型名、端点、密钥摘要、temperature、有效 thinking 和消息角色；匿名调用不读写缓存。总预算覆盖一次入口内的模型降级；原始分块和可见文本分别计时，纯推理不能无限延长等待。取消/超时取消上游。
- LifeAssistantAgent 注册生活搜索、本人预算、本人消费统计、日历四个只读工具。调用时在线程上恢复登录身份，执行后恢复原上下文；限制参数、输出长度、轮次、工具次数和总时间；不使用通用答案缓存。消费查询最多 3000 条，结果显式标记截断，转账不计入收入支出。
- 在原有意图识别之后，对 chat/analysis/life_search/calendar_query 与预算 query 开放灰度；写意图继续使用原流程。Agent 首轮按请求创建/关闭，不持久化状态；回复先完整生成再通过现有 SSE 输出，暂未接入工具进度事件。异常仅在尚未输出且剩余预算有效时回退；SSE 写失败不重放。
- Surefire 固定为 3.5.4，admin 加入 Vintage，让 JUnit 4/5 均可执行。修复此前未发现的 AiPendingActionServiceTest 缺少 Redis fixture 的问题，未改待确认操作的生产存储逻辑。

### 灰度配置

`pnkx-admin/pnkx-admin/src/main/resources/application.yml` 默认保持关闭。上线前先验证实际模型端点支持 tool calling，再通过环境配置开启：

```yaml
ai:
  agent:
    read-only:
      enabled: true
      user-ids: "<允许的用户ID，逗号分隔；*表示所有登录用户>"
      model-ids: "<已验证的模型配置ID，逗号分隔>"
      max-iters: 4
      max-tool-calls: 8
```

显式选择的 `modelId` 或数据库启用模型链首位的默认模型必须在白名单内；空白名单或开关关闭时继续旧流程。`userId` 从认证信息取得，不能由请求或模型工具参数指定。关闭 enabled 即停止新请求进入 Agent；旧流程继续使用升级后的模型客户端。

### 本地验证

后端 `package -DskipTests` 成功；最终可执行 JAR 核对包含 core/OpenAI 扩展 2.0.5 与 OkHttp 4.12.0，不含 okhttp-jvm 重复类。`git diff --check` 通过。

JDK 21（本机 Maven 默认使用 JDK 26，因此验证显式指定 JAVA_HOME）。针对性回归 **67/67 通过**：

```bash
JAVA_HOME=/path/to/jdk21 mvn -f pnkx-admin/pom.xml -pl pnkx-admin -am test \
  -Dtest=AiClientTest,AiClientFallbackTest,AiClientProtocolTest,LifeAssistantAgentTest,AiApplicationWiringTest,AiAgentRoutingTest,IntentDetectionServiceTest,LifeSearchHandlerTest,CalendarQueryHandlerTest,BudgetManageHandlerTest,AiPendingActionServiceTest,AiControllerTest \
  -Dsurefire.failIfNoSpecifiedTests=false
```

覆盖本地 HTTP/SSE、真实 ReAct 双工具循环、401 不重试、旧 OkHttp 调用、角色/参数/缓存指纹、持续分块总超时和取消、纯推理降级、身份隔离与恢复、调用额度、开关/白名单绑定、控制器回退与输出失败不重放、原有只读 handler 与确认缓存 fixture。

A+B 阶段未调用真实供应商、未连接业务实库/Redis 验收、未启动完整生产应用或发布；Spring 测试只验证 AI 相关 Bean 装配。C 首批进展见下；服务端 AgentState 与压缩仍待 D 阶段。

## C 首批实施记录

### 范围与数据流

- A+B 已提交为 `561f757`。C 增加 `operation_plan` 意图，仅当 `ai.agent.planning.enabled=true` 时注册，继续使用写操作 0.72 置信度门槛和原有审计规则。
- C 同时要求只读 Agent 开关开启、用户和模型在原白名单内。未显式选模型时，先固定启用模型链首位的配置 ID，再做相同白名单校验。
- 草稿工具首批只接受 `todo.create`、`note.create`、`diary.create`，每个计划 1–10 步，文本最多 2000 字、标题 255 字、标签和心情 100 字。逐项校验字段；模型不能提供身份或执行业务操作。每轮最多 8 次读取和 3 次草稿工具调用。
- 新迁移 `V1.9.14__ai_plan_sessions.sql` 创建 `px_ai_plan_context`，持久绑定 owner/session/plan/revision，并记录 request key 与 payload hash。同一请求重试复用原预览，并发冲突回滚整个新预览，避免孤立计划。
- 多步骤修订使用 `OperationPlanService.replace`：锁定旧计划并验证版本；新预览与旧计划取消在同一事务提交。新 ID 必须重新确认，旧确认不会执行后继计划。
- Agent 计划的 confirm/retry/cancel 要求会话和版本；确认版本在领取执行租约的同一行锁内检查。重复确认成功计划不重复写库；失败后的重试须重新加载当前版本。
- 只有用户确认才进入既有逐步事务执行、授权与幂等体系。确认和取消同步原请求审计回执；审计失败不把已提交的业务结果报告为失败。
- 草稿生成后模型续答失败仍返回真实卡片，不重放旧 handler。首批仍缓冲答复后发送 SSE，尚未接工具进度事件。

### PC、移动 Web 与悬浮助手

- 三个入口发送 sessionId 和当前消息关联的 planId。跟随当前计划的修改追问可路由到草稿修订。
- 复用 ChatPlanCard / OperationPlans。确认、取消、重试携带实际加载的 revision；Agent 计划同时携带原会话。前后端均拒绝错误会话或缺失版本。
- 单步骤图形编辑继续使用 PlanDraftEditor；多步骤可通过对话重新提交完整步骤，生成新的待确认预览。
- 旧 handler 的 Redis 草稿仍沿用既有接口，尚未全量改为多会话键。C 新 Agent 草稿独立持久化，不覆盖该用户级 Redis 桶。

### 部署与验证

1. 发布前执行新增 Flyway 迁移，仅新增关联表。
2. 默认保持 `ai.agent.planning.enabled=false`。验证真实供应商的工具 Schema 和参数兼容性后再开启；A+B 的用户与模型白名单继续约束 C。
3. 关闭 planning 后停止生成新 Agent 草稿，已存在的计划仍可由用户查看、取消和确认。保留迁移表以校验已有绑定。
4. JDK 21 下 92 项后端针对性测试全部通过，其中临时 MySQL 8 中 12 项事务/执行集成测试未跳过。确认结果返回路径最后调整后，另复跑 7 项 Agent MySQL 测试并打包。
5. 前端基础单测 100/100，聊天/计划契约测试 24/24，Vite/PWA 构建通过。ChatPlanCard 测试现同时覆盖 PC 与移动组件。
6. MySQL 为本轮独立临时容器和测试 schema，结束后清理。未调用真实供应商、未做真实账号/业务实库/浏览器交互/生产验收，未推送或发布。

D 阶段仍需持久多轮、AgentState、压缩及多实例并发控制。当前测试不能证明 SDK 所有 API 与项目 BOM 兼容。

## AI 前端组件库建议

项目已全局接入 `vue-element-plus-x`，PC 聊天与悬浮助手已使用 BubbleList、Prompts、Thinking、XSender。建议沿用并统一输入、取消、消息状态与工具进度；ThoughtChain 只呈现实际业务步骤。业务确认卡保留当前授权与版本检查。本轮未安装新库或升级前端依赖。

其他候选是 Ant Design X Vue（依赖 Ant Design Vue）及 shadcn-vue AI Elements（复制组件源码）。当前项目优先沿用 Element Plus 体系；这是技术建议，尚无用户选型变更决定。

## 参考

- https://github.com/agentscope-ai/agentscope-java/releases/tag/v2.0.5
- https://java.agentscope.io/v2/en/docs/change-log
- https://java.agentscope.io/v2/en/docs/building-blocks/tool
- https://java.agentscope.io/v2/en/docs/building-blocks/context
