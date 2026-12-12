# AgentScope 2.0.5 升级与能力接入方案

日期：2026-12-09。状态：A+B、C 首批与 D 已实现；业务库已迁移至 1.9.15，真实模型工具调用已验证，三项功能配置已开启。代码推送后由用户手动触发 Jpom 构建；运行中应用尚未更新，发布后业务验收待完成。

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

新增 LifeAssistantAgent，接入 ReActAgent + Toolkit。保留服务端开关与用户、模型白名单；当前启用配置见文末发布准备记录。模型能力以实际端点配置和测试为准，不根据模型名推断。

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

## D：服务端多轮（已实现）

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

初次开发时默认关闭；已按用户要求完成供应商检查并开启，当前配置见文末发布准备记录。以下为按用户灰度的配置示例：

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
2. C 阶段初次开发时保持 `ai.agent.planning.enabled=false`；当前已验证并开启，见文末发布准备记录。A+B 的用户与模型白名单继续约束 C。
3. 关闭 planning 后停止生成新 Agent 草稿，已存在的计划仍可由用户查看、取消和确认。保留迁移表以校验已有绑定。
4. JDK 21 下 92 项后端针对性测试全部通过，其中临时 MySQL 8 中 12 项事务/执行集成测试未跳过。确认结果返回路径最后调整后，另复跑 7 项 Agent MySQL 测试并打包。
5. 前端基础单测 100/100，聊天/计划契约测试 24/24，Vite/PWA 构建通过。ChatPlanCard 测试现同时覆盖 PC 与移动组件。
6. MySQL 为本轮独立临时容器和测试 schema，结束后清理。未调用真实供应商、未做真实账号/业务实库/浏览器交互/生产验收，未推送或发布。

后续 D 实现见下。当前测试不能证明 SDK 所有 API 与项目 BOM 兼容。

## D 实施记录

### 服务端状态与上下文

- 新增 `V1.9.15__ai_agent_conversations.sql`：会话状态/租约表、请求回执表、压缩归档表；展示消息增加 turn_id 唯一键。
- ReActAgent 继续按请求创建与关闭，通过请求内 AgentStateStore 暂存完整 SDK 状态（含工具调用与结果）。成功完成后，将快照、展示消息与请求回执在一个 MySQL 事务提交；下一实例从数据库重新恢复。SDK 的中途/失败状态不直接覆盖持久快照。
- 启用 D 后，模型只接收当前问题，前端 messages 不再重复注入。首次使用可从本人展示历史导入受限的普通消息；之后通过消息游标同步非 Agent 的新增展示历史，排除已经持久化的 Agent 轮次。
- 持久摘要作为 USER 参考数据注入，不提升为 SYSTEM。默认超过 48000 字符或 64 条消息时，按完整旧轮次压缩，优先保留最近 4 轮；旧消息和原摘要一起归档。摘要保留用户约束、实体 ID 与未完成事项，但不承担授权作用。超长来源或摘要失败时保留原状态并提示重试，不静默丢弃。
- 最近计划 ID 单独存储，后续修订可从服务端恢复，仍须通过 C 阶段的归属、会话和版本检查。

### 并发、请求去重与清空

- 用户身份在读取缓存回执前校验。状态、回执、展示消息均以认证用户与会话分区；不同用户即使使用相同会话编号也互不读取。
- 使用短事务领取数据库租约，模型调用期间不持有数据库事务。相同会话的并发请求返回忙碌状态，不退回不受协调的旧调用路径；其他会话可并行。
- 租约包含请求预算与少量提交宽限，模型和工具调用仍遵守原总预算。每次模型/工具调用检查租约；计划预览写入在同一事务内锁定会话并检查有效请求。旧实例失去租约后不能覆盖新状态。
- Web 传输与展示历史共用 turn_id；相同请求内容复用成功回执，不再调用模型和工具。相同编号用于不同内容会被拒绝。失败或状态不确定的请求不自动重放，应通过新的用户请求继续。
- Agent 完成时同步保存规范化展示消息，关闭浏览器后仍可恢复。客户端补写通过唯一键去重，不能覆盖服务端已保存的答复；非 Agent 历史继续使用客户端写入。不再使用 select max(id) 获取插入结果。确认回执等独立消息使用新编号，避免覆盖草稿答复。
- 清空时在同一事务清除展示消息、执行快照、计划引用、摘要和归档，失效租约并保留最小请求墓碑。旧会话编号永久失效，迟到的回复不能重新写回；当前 Web 的新建/清空流程已生成新会话编号。已有业务操作计划仍可在计划列表单独查看和处理，不会因删聊天而被自动执行或取消。

### 配置与验收

```yaml
ai:
  agent:
    conversation:
      enabled: false
      max-context-chars: 48000
      max-context-messages: 64
      keep-turns: 4
```

以上为 D 阶段初次验收时的关闭配置；当前迁移已完成且配置已开启，见下方发布准备记录。关闭 D 后停止使用持久 AgentState；已被清空的会话继续拒绝迟到写入。仅适用于当前 Agent 路径，不把所有旧意图处理器改造成有状态 Agent，也不建立跨会话长期偏好。

本轮 JDK 21 下后端针对性回归 **110/110**，其中 **28 项 MySQL 8 集成测试**未跳过；覆盖跨实例恢复、工具消息序列化、身份隔离、重复请求、并发租约、过期实例、清空竞态、历史去重、计划引用、摘要归档与失败保留。前端 **102/102 单测**通过，其中相关聊天/计划契约 24 项也单独复核通过（为子集，不累加）；前后端打包、Vite/PWA 构建与 diff 检查通过。

前端只调整请求编号传输和历史去重，没有实施组件库改造。MySQL 使用本轮独立临时容器与测试 schema，验证结束停止并自动移除。真实供应商、真实账号、业务实库、浏览器交互和生产验收仍待完成。

后端复核命令（本地 MySQL 测试库连接通过 PNKX_TEST_MYSQL_URL 配置，须为 localhost 的 pnkx_test 前缀隔离库）：

```bash
JAVA_HOME=/path/to/jdk21 mvn -f pnkx-admin/pom.xml -pl pnkx-admin -am package \
  -Dtest=AiClientTest,AiClientFallbackTest,AiClientProtocolTest,LifeAssistantAgentTest,AiApplicationWiringTest,AiAgentRoutingTest,AgentPlanToolsTest,AgentPlanIntegrationTest,OperationPlanIntegrationTest,AgentConversationIntegrationTest,AiChatHistoryIntegrationTest,IntentDetectionServiceTest,LifeSearchHandlerTest,CalendarQueryHandlerTest,BudgetManageHandlerTest,AiPendingActionServiceTest,AiControllerTest,PendingPlanReconciliationTest,LocalIntentPlanTest \
  -Dsurefire.failIfNoSpecifiedTests=false
```

## AI 前端组件库建议

已按用户要求单独整理为 [AI 前端组件完善建议](AI_FRONTEND_COMPONENT_PLAN.md)，暂不实施；先继续本方案 D 阶段。

## 后续业务工具扩展

全局功能开关、用户/模型范围及上下文限制已接入「AI配置」的「功能配置」Tab，保存后对新请求即时生效；部署配置作为尚未保存字段的默认值。页面与迁移说明见 [AI 配置管理](AI_CONFIG_MANAGEMENT.md)。

新增查询与跨模块草稿能力见 [Agent 业务工具扩展方案](AI_AGENT_BUSINESS_TOOLS_PLAN.md)。第 3.1–3.6 节已完成代码及本地验证，包括全部候选：药箱、分工和个人导出；完整目录、迁移与验证见该文档第 11 节，尚待发布与真实账号验收。该扩展单独记录，不计入原 A/B/C 首批/D 的完成范围。

报告、知识问答及其他入口复用的详细设计另见 [AgentScope 后续能力扩展技术实施方案](AGENTSCOPE_CAPABILITY_EXPANSION_PLAN.md)，包含模块契约、接口、数据、配置、验收和回退；目前仅完成方案，未实施。

## 2026-12-09 发布准备记录

用户确认：提交并推送代码，同步数据库，开启本轮功能；Jpom 构建由用户手动点击，本轮不触发构建或重启。

- A+B、C、D 实现提交分别为 `561f757`、`996c4a9`、`4ddea63`，已推送至 `origin/main`。
- 业务库迁移前为 1.9.13，无失败迁移。先备份全库结构、聊天表与 Flyway 历史，再使用当前应用所带 Flyway 10.10.0 执行原始迁移文件。1.9.14、1.9.15 均成功，待执行迁移数为 0；四张新增表、turn_id 与唯一索引已核对，原展示消息数量仍为 56。
- 备份现位于工作区外 `~/Backups/pnkx/db-backups-20261209-agentscope/`（2026-12-12 自仓库同级目录 `../db-backups-20261209-agentscope/` 归档迁入），目录仅当前用户可读。迁移日志位于 `/tmp/pnkx-agentscope-release/migration.log`。回退应用时保留新增表和字段，不删除已有会话/计划数据。
- 真实供应商检查使用打包产物的 AgentScope 2.0.5、Reactor 3.6.11 等实际依赖，通过 ReActAgent 流式调用无副作用探针。配置 5（sensenova-6.8-flash-lite）、4（glm-5.3-flash）均完成工具调用与结果续答；另使用应用实际的多步骤 Schema（含嵌套数组与 oneOf），两个模型生成的两步合成输入均通过 AgentPlanService.normalize 校验。探针仅发送合成测试内容，不读取生活数据，不写入业务内容。

当前默认配置及环境覆盖：

| 环境变量 | 默认值 | 用途 |
| --- | --- | --- |
| `AI_AGENT_READ_ONLY_ENABLED` | `true` | 查询 Agent |
| `AI_AGENT_PLANNING_ENABLED` | `true` | 多步骤草稿，仍须用户确认执行 |
| `AI_AGENT_CONVERSATION_ENABLED` | `true` | 服务端状态、会话去重和上下文压缩 |
| `AI_AGENT_USER_IDS` | `*` | 所有已登录用户；可改为用户 ID 列表 |
| `AI_AGENT_MODEL_IDS` | `5,4` | 仅本次已验证的模型配置；新模型须验证后加入 |

需要停止新请求进入 Agent 时设置 `AI_AGENT_READ_ONLY_ENABLED=false`；分别关闭草稿或持久会话可设置对应变量为 `false`。保留数据库结构和已有计划以支持查看及人工处理。部署环境若已有同名覆盖值，以环境值为准。

开启配置后，17 项路由、工具、控制器及 Bean 装配回归通过，JDK 21 后端 package 成功。此前完整针对性回归为 110/110，前端单测 102/102 与生产构建通过。尚未触发 Jpom，因此不能视为线上功能已生效；构建时应同时更新后端与 `pnkx-ui`，以匹配请求编号协议。发布后仍需真实账号验证查询、多轮恢复、草稿确认与清空会话。

## 参考

- https://github.com/agentscope-ai/agentscope-java/releases/tag/v2.0.5
- https://java.agentscope.io/v2/en/docs/change-log
- https://java.agentscope.io/v2/en/docs/building-blocks/tool
- https://java.agentscope.io/v2/en/docs/building-blocks/context
