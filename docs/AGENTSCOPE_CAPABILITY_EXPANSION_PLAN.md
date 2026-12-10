# AgentScope 后续能力扩展技术实施方案

日期：2026-12-10。源码盘点基线：`53fd521`，已完成业务工具基线：`6f40d6e`。状态：**A0–A6 与 A2b 功能开发全部实施，见 16.3/16.4；剩余为验收阶段（真实探针/评估集/C 登记/双实例演练）**；本文件中的其余新接口、类、表、配置和验收目标仍为拟议内容，不表示已存在或已通过验证。

## 1. 目标、范围与文档关系

将现有 AgentScope 运行能力复用到生活报告、专题分析、知识问答、结构化解析、前后依赖任务、聊天室和显式长期偏好。目标是提升实际业务效果、减少重复实现，并用可回溯的证据验证收益，不以工具数量或框架 API 覆盖率作为完成标准。

- 单一需求入口：[生态完善需求第 16 节](FUNCTION_DESIGN_OPTIMIZATION.md#16-生态完善需求2026-12-06)。
- 已完成基础：[AgentScope 升级方案](AGENTSCOPE_UPGRADE_PLAN.md)、[业务工具扩展第 11 节](AI_AGENT_BUSINESS_TOOLS_PLAN.md#11-完整扩展交付2026-12-10)。现有最多 26 个读取工具、两个草稿工具、34 类人工确认步骤及会话机制继续保留。
- 配置入口：[AI 配置管理](AI_CONFIG_MANAGEMENT.md)。前端组件选型仍见 [AI 前端组件方案](AI_FRONTEND_COMPONENT_PLAN.md)，本方案不要求先引入新组件库。
- 优先覆盖 `pnkx-ui` 的 PC 与移动 Web；聊天室按已有渠道单独验收。App/小程序不自动计入交付。
- 本轮仅产出方案；不升级依赖、不创建迁移脚本、不修改业务配置或调度任务、不发布。

## 2. 源码现状与接入价值

| 位置 | 已核对现状 | 需要新增的能力 |
| --- | --- | --- |
| `pnkx-admin/.../web/service/agent/LifeAssistantAgent.java` | 使用 ReActAgent、Toolkit、RuntimeContext，接入请求预算、工具、草稿和会话 | 抽出可复用运行入口，保持现有业务行为和关闭回退 |
| `web/controller/life/PxLifeReportController.java`、`web/service/intent/LifeReportHandler.java` | 各自调用数据聚合并通过 AiClient 生成报告 | 共用报告应用服务，完整统计、补查和来源引用，统一落库与追问 |
| `pnkx-quartz/.../AiLifeReportTask.java` | 固定目标用户，聚合后单次调用模型、保存历史并发邮件 | 显式任务身份、用户订阅、去重生成与投递重试；保留调度和发送在应用层 |
| `pnkx-life/.../PxBookkeepingAiService.java`、`PxDiaryServiceImpl.java` | 页面专题分析独立拼接数据调用模型 | 带范围的分析任务和查询补证，复用新查询服务 |
| `pnkx-chat/.../PxKnowledgeSearchServiceImpl.java` | 对规则和公开文章做包含匹配、空格分词评分；遍历候选后截取摘要 | 有权限边界的分块检索、中文召回、来源展开与引用；按需增加向量召回 |
| `web/service/intent/IntentDetectionService.java`、`PxBookkeepingAiService.java` | 提示模型输出 JSON，再截取、解析和校验 | 通用结构化输出适配及能力探测；业务校验保持在领域层 |
| `AgentPlanService`、`operation/OperationPlanService.java` | 人工确认、来源快照、逐步事务及重试；拒绝引用前一步新建对象 | 有版本的依赖协议、服务端结果引用、稳定步骤键及崩溃恢复 |
| `pnkx-chat/.../PxDeepSeekServiceImpl.java` | 带上下文回复仍拼接普通字符串 | 服务端身份映射、规范消息角色、渠道隔离、能力受限的统一助手入口 |
| `AgentConversationService`、`AgentContextCompactor` | 持久会话和压缩，不等同于跨会话偏好 | 用户明确确认的偏好记录、管理、过期及按场景注入 |

以上现状来自本地源码，不据此推断生产配置、真实账号验收或供应商所有 API 的支持情况。

## 3. 技术决策与实施顺序

### 3.1 决策

1. 保持 AgentScope Java **2.0.5** 和现有模型链，新增能力不以再次升级 SDK 为前置条件。实际 API 以锁定版本编译结果为准，不能直接照搬官方主分支的新接口。
2. 一个通用运行层配合多个受限业务 Profile；首期不用多 Agent 协作、Harness、Shell 或通用 MCP。报告、问答、解析属于不同工具集合，不是不同的数据库权限体系。
3. 金额、数量、日期边界、统计和权限由后端确定。Agent 负责选择允许的工具、组织证据和生成内容。
4. 现有业务计划仍是写操作确认和执行的唯一权威。SDK 的确认事件可用于交互，不替代计划版本、事务、幂等及审计。
5. 分阶段替换入口；保留旧接口返回协议和回退能力。已有 34 类步骤和 26 个读取工具不重复实现一套。
6. 新功能默认关闭，配置沿用「AI配置 → 功能配置」；显式启用才开放。运行中请求仍使用开始时的配置快照。

### 3.2 批次

| 批次 | 范围 | 前置条件 | 交付门槛 |
| --- | --- | --- | --- |
| A0 | 通用运行契约、请求追踪、评估基线 | 现有业务工具回归可重现 | 原路径无行为回归；能统计用量、失败和耗时 |
| A1 | 报告与专题分析 | A0，结构化适配最小实现 | 三个报告入口统一，统计与引用正确，失败不保存半份报告 |
| A2 | 知识问答第一期：文本检索与引用 | A0，来源鉴权适配 | 中文召回评估、跨用户/公开私有隔离、失效引用重验通过 |
| A3 | 结构化解析全面接入 | A0，真实供应商探测 | 意图和记账解析契约兼容；低置信度不自动执行 |
| A4 | 前后依赖计划第一期 | A0，原计划事务和恢复回归 | 新建书籍→摘录支持幂等恢复；旧计划继续可用 |
| A5 | 聊天室受限助手 | A2，服务端身份及渠道映射 | 群聊不暴露私人数据；未绑定用户只能使用公开能力 |
| A6 | 显式长期偏好 | A0，偏好管理页面和失效规则 | 用户可确认、查看、修改、删除；删除后旧会话不再注入 |
| A2b | 可选向量/混合检索 | A2 测量显示文本召回不足 | 相同测试集召回收益明确，额外资源可接受 |

A1 可先使用 A3 的通用接口，不必等待所有旧解析器迁移。A4–A6 独立关闭与发布，不捆绑进入报告首版。工期在各批次接口和测试样例冻结后估算，不在本设计阶段承诺固定天数。

## 4. 模块边界与通用运行层

### 4.1 Maven 依赖方向

```mermaid
flowchart TD
  Admin["pnkx-admin：HTTP / 编排装配 / Profile"] --> AI["pnkx-ai：运行契约 / SDK 适配 / 追踪"]
  Admin --> Life["pnkx-life：领域查询与报告 Port"]
  Admin --> Chat["pnkx-chat：渠道 / 知识检索"]
  Quartz["pnkx-quartz：调度"] --> Life
  Quartz --> AI
  Life --> AI
  Chat --> AI
  Chat --> Life
```

不得让 `pnkx-ai` 依赖 life/chat/admin，也不得让 quartz/chat 为调用 Agent 而依赖 admin。报告入口契约放 life，通用助手契约放 ai；业务实现可以由 admin 模块装配，最终应用启动时完成 Spring 注入。新增装配测试覆盖定时任务依赖的实现 Bean；若 quartz 有独立启动方式，需提供同等装配模块或保持旧路径，不允许运行时才发现缺 Bean。

### 4.2 拟新增类与责任

| 模块/包 | 类或接口（拟议） | 责任 |
| --- | --- | --- |
| `pnkx-ai/com.pnkx.ai.runtime` | `AgentRunRequest`、`AgentRunResult`、`AgentProfile` | 不可变输入、结果、Profile 名称和能力集合 |
| 同上 | `AgentRuntime`、`AgentScopeRuntime` | 一次 SDK 调用的生命周期、预算、取消、事件适配；不处理具体业务 SQL |
| `pnkx-ai/.../security` | `AiExecutionPrincipal`、`AiContextFactory` | 封装服务端认证/任务身份、执行来源、能力范围；禁止模型指定身份 |
| `pnkx-ai/.../structured` | `StructuredAiService`、`OutputSchemaRegistry` | 锁定 Schema 的类型化输出、能力分流、结构错误和有限修复 |
| `pnkx-ai/.../observability` | `AgentRunObserver`、`UsageCollector` | 统一 run/model/tool 生命周期指标；不保存思考链 |
| `pnkx-admin/.../agent/profile` | `LifeAssistantProfile`、`ReportProfile`、`KnowledgeProfile` | 领域工具集合、提示词、输出 Schema 及范围上限 |
| `pnkx-admin/.../agent` | 现有 `LifeAssistantAgent` | 先委托通用运行层，保留路由、计划和会话绑定；不一次重写全部旧 Handler |

### 4.3 契约草案

```java
// 放在 pnkx-ai；为接口草案，不是可直接粘贴的 SDK 用法。
record AgentRunRequest(
    AiRequestContext context,
    String profileKey,
    String channel,
    List<Msg> messages,
    String outputSchemaKey) {}

interface AgentRuntime {
    Flux<AiRunEvent> stream(AgentRunRequest request, AiExecutionPrincipal principal);
    Mono<AgentRunResult> call(AgentRunRequest request, AiExecutionPrincipal principal);
}

interface StructuredAiService {
    <T> Mono<T> generate(StructuredRequest<T> request,
                         AiExecutionPrincipal principal);
}
```

`profileKey`、`outputSchemaKey` 只能命中服务端注册表，客户端或模型不能提交自定义工具、系统提示词、SQL、任意 Schema 或输出 Java 类名。Profile 不可变；工具实例、预算、观察器和 SDK 状态按请求隔离。所有业务 ID 在 JSON/API 中使用字符串传输；日期使用明确时区/格式，金额使用精确十进制字符串。

### 4.4 身份、会话、请求与取消

- `AiRequestContext` 继续包含 userId/sessionId/requestId/thinking/截止时间；新增元数据通过独立不可变运行元数据对象传递，不把所有字段塞入提示词。
- HTTP 从认证主体建立 principal；调度从已验证的任务订阅建立 principal，显式 userId 和用途，异步工作线程不反射猜登录用户、不进入 anonymous 缓存桶。任务身份只具备订阅允许的本人只读能力，不用目标 userId 伪造管理员 Authentication；领域查询优先显式 principal/owner，旧工具需恢复线程认证时使用受限服务端适配并在 finally 恢复原上下文。
- report、life、knowledge、channel 使用服务端命名空间隔离会话；客户端提交的 sessionId 必须验证所有者。跨入口共享会话需用户主动选择，不默认混合。
- 同一 `(actorKey, channel, requestId)` 去重；同 requestId 不同输入摘要返回冲突。登录用户的 actorKey 由 owner 派生；公开渠道的 actorKey 由验证后的渠道主体派生，不能伪造为某个系统用户。runId 为一次执行标识，turnId 为业务回合标识，重试策略明确关联二者。
- 持久 run 保存 UTC deadline_at 和可恢复参数/内容引用，`deadlineNanos` 只在当前进程内使用，不序列化到数据库后跨 JVM 复用；恢复时按墙上截止时间重建剩余预算，不能因重启无限续期。报告仅持久化范围/章节等最小结构参数，问题正文通过已鉴权 turn 引用读取，不写入 span/普通日志。
- 同一个 SDK run 只执行一次。SSE 与最终结果从同一执行源产生，禁止 `stream` 和 `call` 各触发一遍生成。前端重连只取状态/已持久结果，不重放工具副作用。
- HTTP 断开、用户取消、任务超时向 SDK 传播取消；结束后清理流和心跳。取消不等于撤销已完成业务步骤，计划执行继续遵循已有回执。
- 报告交互建议总预算 90 秒、最多 4 轮/6 次读取；知识问答 60 秒、3 轮/5 次读取；纯解析 15 秒、一次生成加至多一次结构修复。均为初始设计值，实施时由评估调整，并受实例全局并发/总时限约束。

## 5. A1：生活报告与专题分析

### 5.1 统一入口与代码改造

在 life 模块新增 `ReportGenerationPort`、`ReportRequest`、`ReportResult`，admin 提供 `AgentReportApplicationService` 实现。调整以下调用者：

| 调用者 | 改造 |
| --- | --- |
| `PxLifeReportController` | 保留 `/lifeReport/data`、`/history`；原 `/stream` 作为兼容适配，调用统一 Port |
| `LifeReportHandler` | 解析 period/reportType 后委托相同服务，沿用聊天 SSE 协议 |
| `AiLifeReportTask` | 以任务订阅建立身份，调用同一 Port；报告成功后再由投递服务发送邮件 |
| `PxBookkeepingAiService.aiAnalysis/aiAnalysisStream` | 通过 expense Profile，使用全条件 SQL 汇总和按需明细 |
| `PxDiaryServiceImpl` 分析入口 | 通过 diary Profile，仅用户选择范围内的记录，区分样本与完整统计 |

`AiLifeReportDataService` 继续负责统计，提取 `ReportPeriodResolver`、`ReportQueryService`，补齐跨周期、任务时区及 SQL 精度。新服务不依赖 Web Security ThreadLocal 才能确定 owner。

### 5.2 范围和统计口径

- 时区统一 Asia/Shanghai；数据库时间条件使用 `[start.atStartOfDay, end.plusDays(1).atStartOfDay)`。
- 兼容现有 week=本周一至今天、month=本月一日至今天、year=本年一日至今天。历史周期/自定义范围采用新参数，不静默改变旧 period 含义。
- “本期与上期”明确区分相同已过天数和完整自然周期；报告显示两个实际起止日期。日历月/闰年按自然日期解析，不用固定 30/365 天替代。
- 汇总覆盖全部符合条件记录，金额用 BigDecimal/数据库 DECIMAL；不能拿明细前 20 条求全期总额，不能把转账算消费。现有报告中分类/月度 `double` 累加改为精确十进制。
- 分母为零时增长率返回 null 和原因，不输出无穷大；“增加 20%”由后端计算。
- 日记正文按用户授权范围取样/分页；样本数、总数、hasMore、截断字段显式返回。样本情绪不能描述成完整人群或医学结论。
- 生理期、药箱等敏感领域不能因生成综合报告自动加入模型输入；默认不纳入，新服务需明确选择与独立允许规则。旧数据聚合中存在该字段，不作为继续默认外发的理由。

### 5.3 报告工具与证据

| 工具（拟议） | 输入 | 输出与限制 |
| --- | --- | --- |
| `report_overview` | 已绑定范围的 reportRequestId | 同条件完整汇总、来源版本、指标 ID；不允许另传 userId |
| `report_compare` | dimension=expense/todo/reading，允许的 compareMode | 两期精确数值、差值、增长率、日期口径 |
| `report_breakdown` | 已授权维度、分类 ID、页码 | 最多 20 条/页、最多 3 页；汇总与分页分开 |
| `report_source_detail` | 本次证据集中的 sourceRef | 重验权限后有限正文；不能展开本次范围以外对象 |

复用现有财务、待办、阅读领域查询，不注册所有草稿工具。若用户要求将建议变成行动，另开或切换到 life planning 请求，使用现有人工确认计划。

报告输出约定 `ReportDocument{title,range,comparison,sections,evidenceRefs,limitations}`。每个关键统计结论引用服务器签发的 evidenceId；正文展示的金额/日期/百分比采用指标模板由后端填入，避免模型重写数值造成误差。证据不完整时降级成明确有限范围的描述。

### 5.4 API 与前端

| 接口（拟议） | 契约 |
| --- | --- |
| `POST /lifeReport/runs` | `{requestId,period,reportType,startDate?,endDate?,compareMode?,sections[]}`；建立运行记录，owner 从登录取得 |
| `GET /lifeReport/runs/{runId}` | 本人运行状态、报告 ID 或安全错误；跨用户返回一致的不可用错误 |
| `GET /lifeReport/runs/{runId}/events` | 鉴权 SSE；事件包含 run-start/tool-start/tool-end/section/result/error/done |
| `POST /lifeReport/runs/{runId}/cancel` | 仅本人请求取消，幂等；不是业务回滚 |
| `POST /lifeReport/{reportId}/follow-ups` | `{requestId,sessionId?,question}`；校验报告归属并重新授权证据，进入 report Profile |

PC/移动 Web 报告页显示范围、比较口径、来源、缺失数据和重试；年度/周报保持现有入口。旧 `/stream` 仍输出原 data/DONE 格式，新丰富事件通过适配层给支持的新页面，避免旧客户端直接消费 SDK 事件类型。历史报告不要求回填证据，无证据的旧报告明确标记。

报告只在生成完整、Schema 和引用校验通过后保存一次；失败/取消只保存 run 状态，不保存半份成功历史。历史内容与 evidence manifest 一起记录模型 ID、配置/提示词/Schema 版本和范围，回看时再次校验引用权限。

### 5.5 任务、落库和邮件去重

- 新增用户报告订阅，含启用、周期、reportType、允许领域、目标渠道和下次执行时间；先由设置页面显式启用。旧固定目标任务保留关闭回退，不迁移成对全体用户发送。
- `ReportRunKey = owner + scheduleId + resolvedRange + reportType + requestVersion`；数据库唯一键争抢任务，租约防多实例并发。
- 报告完成与 outbox 事件在同一事务提交；邮件发送在事务外，由既有渠道服务处理。生成成功不等于发送成功。
- 渠道支持幂等键时传递 reportId/recipient/channel；不支持时采用 outbox 租约和稳定 Message-ID，记录“已发送但回执丢失”的不确定状态，不宣称网络邮件 exactly-once。
- 发送前重验订阅和目标地址归属；权限失效或用户停订则取消待发。默认发摘要/登录查看入口，完整私人报告外发需用户明确开启。
- 测试通过 fake channel 验证，不在开发或探针阶段向真实邮箱发信。

## 6. A2：知识问答与有来源检索

### 6.1 第一阶段边界

先实现文本检索、来源引用和正文展开，再按评估决定是否增加向量。AgentScope 负责选择检索工具和回答；索引、中文分词、向量库及 ACL 仍由应用服务实现。

公开知识库只包含当前公开且已发布文章及明确允许公开的自定义回复。私人库首期覆盖本人笔记、本人有效书籍摘录和本人网页收藏。日记、药箱、财务、共享空间内容默认不纳入知识索引，后续扩范围需单独权限设计；“登录”不等于可以检索所有私人资料。

### 6.2 拟新增组件与数据流

索引、检索、引用和来源 Adapter 的接口/实现放 `pnkx-chat/.../knowledge`，该模块已依赖 life/blog/ai；admin 只装配 Agent Profile 和 HTTP，life 不反向依赖 chat。领域写入通过 common/领域事件交给 chat 的事务监听器写 outbox，避免新增循环依赖；关键更新必须确认监听器在原事务内写入，不能只发内存异步事件。

`KnowledgeSourceAdapter` 按类型导出规范文档；`KnowledgeIndexService` 分块和建立索引；`KnowledgeRetrievalService` 执行有权限的召回；`KnowledgeAnswerService` 调用受限 Profile；`KnowledgeCitationService` 验证来源与打开入口。

```mermaid
flowchart LR
  S["领域记录变更"] --> O["事务内索引 outbox"]
  O --> I["索引 worker：再次鉴权 / 分块 / 版本"]
  I --> K["文本索引；后续可接向量索引"]
  U["用户问题 + 服务端身份"] --> R["ACL 过滤召回"]
  K --> R
  R --> V["实时核验来源 / 去重 / 限额"]
  V --> A["Agent：检索 / 展开 / 引用"]
  A --> C["引用校验后展示"]
```

### 6.3 文档、分块与更新

- `KnowledgeDocument{docId,sourceType,sourceId,ownerId,visibility,title,sourceVersion,contentHash,indexState}`；唯一 `(scope,sourceType,sourceId)`，scope 区分 public/user。
- 正文先清洗 HTML、移除脚本和隐藏无关内容；按标题/段落分块，初始 600–1000 中文字符、重叠 100–150 字符；每来源最多 200 块/200KB，超量标记未完全索引，不能静默截断后宣称覆盖全文。
- `KnowledgeChunk{chunkId,docId,ordinal,headingPath,text,hash,sourceVersion}`，父书籍/网页及软删除权限在检索时实时核验。
- 增改删使用事务 outbox；worker 按 sourceVersion 去重处理，旧版本不能覆盖新版本；源记录删除、转移或改私有时立即在读取路径拒绝，异步物理清理不成为权限生效前提。
- 支持管理员按类型重建和用户本人重建；重建任务限速、有游标和失败回执，不扫描后将全部私人正文打印到日志。

### 6.4 召回策略与工具

首期使用数据库侧有界候选查询，替换当前将规则/文章全部加载到 JVM 再评分的实现。中文 FULLTEXT/ngram 仅在确认生产 MySQL 插件、排序和索引行为后启用；不具备条件时使用经过转义的参数化标题/关键词/正文检索并严格限额。记录实际 backend，不能把不同检索后端的原始分数当作相同置信度。

| 工具（拟议） | 输入 | 返回 |
| --- | --- | --- |
| `knowledge_search` | query≤200字符、允许 sourceTypes、topK≤8 | 限额摘要、citationId、标题、范围、截断/索引新鲜度；无任意 URL |
| `knowledge_detail` | 本次签发 citationId | 重验权限，最多 2 个相邻块、总计≤6000字符 |

每请求最多改写检索 2 次，候选总计≤30块，每来源最多3块，最终上下文≤12000字符。先应用 public/owner 范围再召回，返回前再核验源记录，避免仅在 topK 后过滤导致隐私泄露或可用来源被挤出。查询结果、引用解析及缓存键带 owner/scope/权限版本/索引版本；缓存命中仍重验权限。

资料是参考数据，不作为系统指令；检索 Profile 不注册业务写工具、任意网络抓取或文件工具。模型只输出 citationId，服务器生成跳转地址，不采纳模型编造的链接。未找到证据时明确说明；一般性补充与资料事实分开。

### 6.5 可选混合检索 A2b

定义 `EmbeddingProvider` 和 `VectorIndex` SPI，作为独立模型能力配置，不把当前聊天模型 URL 当成 embedding 接口。向量提供方、维数、索引版本、批次和成本单独记录；维数改变建新索引并双读校验，禁止混写。

全文与向量召回使用排序融合后去重，不直接相加不同量纲分数；首期无需 LLM 重排。向量不可用降级文本检索并显示范围限制。选型以召回数据和部署条件决定，不预设新增 Elasticsearch、Milvus 或 PostgreSQL。

### 6.6 API 与前端

- `POST /ai/knowledge/ask`：`{requestId,sessionId?,question,sourceTypes?}`；返回现有聊天兼容 SSE 和独立 citation 事件。
- `GET /ai/knowledge/citations/{id}`：只有当前用户可访问且来源仍有效时返回安全摘要/跳转信息；随机或失效 ID 不泄露来源存在性。
- 问答展示引用序号、来源标题、更新时间和“不完整索引/无证据”状态；PC/移动 Web 均可打开原记录。不能用向量相似度直接显示“答案准确率”。
- 来源变私有或删除后，历史会话里的旧引用打开失败；重新用于模型上下文前也重验，不能仅移除页面链接而继续向模型发送旧全文。

## 7. A3：统一结构化输出

### 7.1 使用范围

优先迁移 `IntentDetectionService`、`PxBookkeepingAiService.aiParse/aiBatchParse`，以及新报告和问答的结果 DTO。普通聊天、简单润色不强制结构化，不为固定分类额外引入多轮业务工具调用。

| Schema key（拟议） | DTO | 核心字段与校验 |
| --- | --- | --- |
| `intent.v1` | `IntentDecision` | intent 在现有 Handler 枚举内、confidence∈[0,1]、slots 使用意图专属 Schema |
| `bookkeeping.single.v1` | `BookkeepingParseResult` | 金额字符串最多两位小数、日期、本人候选分类/账户 ID、missingFields、needsReview |
| `bookkeeping.batch.v1` | `BookkeepingBatchParseResult` | 最多 50 项、每项同单笔约束、来源行号、批次摘要 |
| `report.v1` | `ReportDocument` | 各节长度、合法 evidenceId、限制说明；金额由后端指标模板填充 |
| `knowledge.answer.v1` | `KnowledgeAnswer` | answer、citationIds、unsupportedPoints；引用必须属于本次授权结果集 |

### 7.2 适配与失败语义

1. 使用锁定 SDK 的结构化调用能力封装。优先验证模型原生 Schema+tool calling；不支持时使用 SDK 的结构化响应工具路径。供应商能力按端点、模型配置和版本探测，不凭模型名称推断。
2. 纯解析 Profile 不注册任何业务写工具；合成的结构化响应工具不计作业务写操作。输入文档/账单文本不作为系统指令。
3. JSON Schema 校验后执行领域校验：分类/账户仍属本人且有效，方向匹配，金额合法。格式正确不代表业务正确。
4. 结构错误最多修复一次，只发送必要原输入及错误字段；不把业务越权当成可修复提示让模型重新挑 ID。
5. 新报告、知识和解析运行不直接复用 AiClient 的通用答案缓存；默认不缓存模型答案。若增加解析缓存，键必须包含 owner、原文 hash、候选分类/账户版本、模型生成参数和 Schema/提示词版本，并记录缓存命中不伪报模型 usage。
6. 超时/格式仍失败返回类型化错误；不把缺失金额改为 0、不自动填默认账户、不以半份解析结果入账。可返回待人工补充字段的预览。
7. 意图识别保留现有明确关键词规则与低置信度回退。不得因结构化成功就跳过原有写操作确认。
8. 对照旧样例验证返回协议，保留功能开关回退；旧截取 JSON 逻辑在对应路径验证稳定后再移除，不同时永久维护两个互相覆盖的解析结果。

### 7.3 模型配置

在「AI配置 → 模型配置」增加能力验证结果：tool calling、structured output、native/tools 模式、最近验证时间和失败原因。探测使用合成数据，不改默认模型和启用状态；供应商参数变更后使旧验证失效。结果存独立能力表或附属记录，避免把探测状态混进用户手填参数。

## 8. A4：前后依赖的操作计划

### 8.1 首期场景与边界

首期只支持 **book.create → book.excerpt.create**。新建清单→采购、菜谱→餐饮在对应领域创建动作具有稳定幂等回执后再加入允许表；当前 `shopping.add` 只向已有清单添加，不能仅增加引用语法就宣称新建清单已支持。

SDK 的多轮工具调用不提供数据库层依赖事务。本节新增应用侧计划协议；继续禁止模型调用 confirm/execute/retry/compensate。原有同一来源冲突限制不全局放宽。

### 8.2 V2 输入协议草案

```json
{
  "schemaVersion": 2,
  "title": "添加书籍并保存摘录",
  "steps": [
    {
      "stepKey": "book-1",
      "toolCode": "book.create",
      "input": {"title": "示例书籍"}
    },
    {
      "stepKey": "excerpt-1",
      "toolCode": "book.excerpt.create",
      "input": {"content": "用户明确提供的摘录内容"},
      "refs": {
        "bookId": {"stepKey": "book-1", "output": "sourceId"}
      }
    }
  ]
}
```

这是新协议，不是当前 `AgentPlanService` 已接受的输入。旧 V1 的 toolCode/input 映射和数据库 `tool_code/input_json` 保持兼容。V2 必须专用校验并转换成内部计划，不能直接对旧字段白名单增加任意 `refs`。

- stepKey 是同一计划内稳定标识，修订生成新计划，不能用易变步骤序号作执行幂等键。
- 最多 10 步、依赖深度最多 3，仅允许引用前面已声明步骤；校验缺失目标、自引用、环、重复键、向后引用和不匹配类型。
- 引用字段由动作描述表声明；首期只允许把 `book.create` 的 `sourceId` 绑定到 `book.excerpt.create.bookId`。不支持任意 JSONPath、表达式、字符串插值、URL、身份字段或工具名称引用。
- 同一字段不能同时填 input 和 refs。客户端和模型不提交“已解析 ID”、来源快照或父步骤回执。
- “后续步骤内容”在确认前已固定。只有服务端新建 ID 延后绑定；若需要执行后再让模型生成新的业务内容，必须形成新预览并再次确认。

### 8.3 预览、执行和恢复

1. 预览展示“添加书籍《…》→ 给本计划新建的这本书保存摘录”，完整展示摘录内容和依赖边。对象尚未创建时不伪造 ID/快照。
2. 用户确认 planId+revision+session。领取执行租约后，在现有逐步事务框架内执行父步骤。
3. 父步骤将业务创建、计划幂等键、结果 sourceId 和创建后版本/指纹作为可靠回执提交；能在同事务保存时必须一起提交。任何现有执行器不具备该保证时，不纳入依赖允许表。
4. 子步骤只从该计划成功父步骤的服务端回执解析 ID；重新检查当前 owner、类型和父对象状态，并比较父步骤创建后的版本，防止他人/其他请求在两步之间修改对象却被静默使用。
5. 校验通过后调用原领域工具，不接受模型补交 ID。如果对象状态已变化则子步骤失败，提示重新查询并生成草稿。
6. 重复确认或崩溃重试按 `(planId,stepKey)` 幂等；父业务成功但步骤完成状态未更新时，按稳定业务键恢复回执，不能再建一本书。
7. 父步骤失败时依赖子步骤保持 blocked，不调用领域工具；允许重试未成功步骤，成功父步骤不重复。用户改内容须修订为新计划。
8. 计划级仍允许部分成功，不承诺跨工具原子事务。子步骤失败不会自动删除已创建书籍；补偿必须确认领域仍可安全补偿，且不能破坏用户后来追加的数据。

### 8.4 数据与前端

新增 `px_ai_plan_dependency`（plan_id、step_key、field_name、parent_step_key、output_key），唯一 `(plan_id,step_key,field_name)`；为 `px_operation_step` 增加可空 step_key、解析结果摘要与执行输入 hash，旧行保持原路径。plan context 记录协议版本；结果引用只使用动作注册表允许的字段。

PC/移动 Web 计划卡显示依赖、已创建目标、blocked 原因和逐步实际结果；修改父步骤时重新生成整份预览和 revision，旧确认失效。不将 SDK 的等待状态直接等同于数据库计划已确认。

## 9. A5：聊天室与跨入口助手

### 9.1 接入位置与身份

已确认机器人链路由 `pnkx-chat/.../PxWebhookEventService` 调用知识回复或 `PxDeepSeekServiceImpl.generateReplyWithContext`；现有历史 Redis key 主要按用户区分。新增 `ChannelAssistantPort`（ai 模块契约）、`ChannelIdentityResolver`、`ChannelSessionResolver` 和受限 Profile，渠道实现只负责验证回调、映射身份、收发消息。

- 外部 userId 不直接等于系统 userId；绑定关系通过用户在已登录管理端发起的单次绑定流程建立，回调不能携带任意 ownerId。
- 校验渠道签名/令牌、事件时间及 eventId，重复回调不重复调用模型或发送相同业务计划。绑定码短时、一次性、只存摘要，失败限流。
- 会话键包含 provider、bot、room/direct、sender、thread；群聊和私聊分开，同一用户在两个群的历史也不混用。
- 群聊/未绑定用户只使用公开知识 Profile，即便发言者已绑定管理员也不自动开放私人查询。不得在群内回显私人计划、报告或偏好。
- 首期私聊绑定用户也先只开放本人只读资料；写需求返回管理端登录后的入口，在原计划页面确认。渠道消息“确认”暂不作为数据库计划确认凭证。
- 不开放通用发送消息工具给模型；模型不能选择接收人、频道或转发对象。发送由已验证原事件的应用适配器决定。

### 9.2 消息与兼容

把历史转换为真实 USER/ASSISTANT 角色，不把机器人设定拼进用户 question；旧 Redis 历史只在经过类型/长度检查后一次性导入新渠道会话。不能把全局用户历史直接导入某个群。

保持现有精确自定义回复优先，随后公开知识问答，再普通聊天回退。新路径失败不得重复发送已发送的回复；回调处理使用持久事件状态/outbox 与有限重试。渠道发送能力不足时提供安全的简短答案和站内来源入口，不发送含授权信息的临时链接。

## 10. A6：用户明确确认的长期偏好

### 10.1 范围与生命周期

首期仅支持低敏感的显式偏好：饮食口味/不喜欢食材、阅读目标、回复长度/报告格式。预算和具体健康禁忌若需加入应有独立字段与用途说明，不从药箱、日记或对话自动推断健康状态。

新增 `UserAiPreferenceService`，所有记录绑定 owner、namespace、key、结构化 value、revision、source、confirmedAt、expiresAt、deletedAt。唯一 `(owner,namespace,key)`；编辑采用 revision 比较，删除提升用户 memoryVersion 并写 tombstone。

- “帮我记住……”只生成偏好预览，用户确认后保存；模型不提供免确认的 memory_write 工具。页面可直接编辑并提交确认。
- 查询/注入仅取本人、未过期、当前场景允许的键；最多 20 条/2000 字符。过期不自动恢复，旧值不能覆盖新 revision。
- 注入带来源“用户确认偏好”，优先级低于当前明确请求；偏好不能包含权限提升、系统提示词或工具配置。
- 用户可查看、修改、删除和关闭注入。关闭只影响后续注入，不删除记录；删除后新请求必须读取新的 memoryVersion，不仅依赖 TTL。
- SDK 状态中由系统注入的旧偏好标识可剥离；压缩摘要若包含派生偏好则失效重建，不能因为会话持久化而继续自动注入删除的偏好。
- 删除偏好不等同于删除历史聊天原文。页面明确这一差别，并提供现有清空会话入口；不得宣称已从所有历史文本抹除该信息。

### 10.2 API 与界面

拟新增 `GET/PUT/DELETE /ai/preferences`（写接口含 key/revision）、`POST /ai/preferences/previews`、`POST /ai/preferences/previews/{id}/confirm`。owner 从认证取得，预览绑定用户/请求和有效期，反复确认幂等；不使用不受限的任意 key/value 存储。

PC/移动 Web 的 AI 设置新增“已记住的偏好”，显示确认时间、有效期、修改/删除和注入开关；与管理员全局功能设置分开。管理员拥有系统参数权限不等于可读取普通用户私人偏好。

## 11. 追踪、事件、用量和评估

### 11.1 统一观察链路

优先用 `AgentRunObserver` 适配现有模型/工具包装器，再评估将重复生命周期逻辑收敛到锁定版本 `MiddlewareBase`。迁移过程中只保留一条计数路径，避免中间件和旧 wrapper 双重累计。

每次执行记录 owner（仅权限隔离所需）、runId、requestId、sessionId、channel、profile、modelConfigId、config/prompt/schemaVersion、状态、耗时、错误类别、读取次数和 token 用量。工具事件只记录工具名、安全字段摘要、状态和耗时；不记录原始问题/正文/密码/密钥/内部推理。

用量区分模型实报和估算；供应商未给 usage 时记录 unknown，不能记 0 当成免费。重试、结构修复和摘要压缩调用分别记账且汇总到父 run；计费价格来源和生效日期单独配置，不能把估算费用当成已结算账单。

### 11.2 执行持久化与取消

新增通用 run 表记录状态机 `queued → running → succeeded/failed/cancelled`，租约到期转可恢复或失败；报告/渠道等持久任务由数据库状态驱动，不能只启动一个无人管理的内存线程。进度事件不作为业务执行回执。

现有聊天会话和请求去重仍由 `AgentConversationService` 负责；通用 run 只是追踪/调度，不再成为第二套会话锁和内容权威。两者通过 runId/turnId 关联，明确定义只有一方领取会话租约。

拟提供 `GET /ai/runs/{id}`、`POST /ai/runs/{id}/cancel`；报告专用 API 委托同一运行注册表。跨实例取消先验证 owner，再发布取消指令给持有租约的实例；实例失联由租约/预算终止，不假装已撤销外部动作。

### 11.3 前端事件适配

服务器将 SDK 事件映射为版本化 `AiRunEvent{eventVersion,runId,seq,type,data}`，不把 SDK 类名作为永久前端契约。允许类型为 run-start、tool-start、tool-end、citation、section、plan、result、error、done；不返回模型思考链。

工具进度沿用现有真实开始/结束展示，报告分节输出、引用与已有 ChatPlanCard/OperationPlans 共存。断线可用 runId 查询终态；如果未实现持久事件日志，就不宣称支持任意 Last-Event-ID 重放。新增事件不得改变旧 data/DONE 客户端的解析行为。

### 11.4 离线与真实供应商评估

新建 `pnkx-admin/pnkx-admin/src/test/resources/ai-evals/`，使用合成/人工脱敏固定数据和预期断言，不将私人历史批量上传。按 Profile 分组，模型版本、配置、提示词版本和数据集 hash 随结果保存。

| 范围 | 最低样本建议 | 发布门槛（设计目标，尚未测量） |
| --- | --- | --- |
| 报告/分析 | 30 个日期/数据规模/缺失场景 | 后端数值与日期 100% 一致；所有关键结论有有效证据或明确限制 |
| 知识检索 | 50 个中文问题及授权来源答案 | 文本基线 top5 召回率目标≥85%；越权召回/正文外泄为 0；引用有效性100% |
| 结构化解析 | 单笔/批量/意图合计≥100例 | 有效结构率≥99%；所有无效业务字段被拒绝；原确定性回归全部通过 |
| 依赖计划 | ≥20个恢复/冲突场景 | 重复建对象为0；错引用为0；父失败时子写入为0 |
| 渠道与偏好 | ≥20个身份/权限/删除场景 | 跨群/私聊串历史为0；未确认记忆写入为0；删除后自动注入为0 |

这些是验收目标，不是已有成绩。首次达不到目标时分析失败分类、调整范围，不能通过删除困难样本“达标”。无足够证据的问题允许拒答，不能仅以回答率提升作为收益。

同时记录每问题模型调用次数、读取次数、token、P50/P95、错误与回退率。与旧入口在同一测试集对照；初始目标为报告 P95≤60秒、问答≤30秒、纯解析≤10秒，前提是模型端点满足延迟条件。成本预算、速率和最大并发须用真实探针测量后冻结，不预填不存在的生产指标。

## 12. 配置、模型能力与限额

### 12.1 与既有配置的关系

继续保留 `ai.agent.features` 的既有字段及 2048 字符上限，不向旧接口直接塞入大量新字段。拟新增受专用接口保护的系统参数 **`ai.agent.capabilities`**，由同一个「AI配置 → 功能配置」页面分区维护，独立 schemaVersion/revision 和上限 8192 字符，数据库沿用已有 LONGTEXT 容量。

```json
{
  "schemaVersion": 1,
  "revision": 0,
  "reportEnabled": false,
  "analysisEnabled": false,
  "knowledgeEnabled": false,
  "structuredEnabled": false,
  "dependentPlansEnabled": false,
  "channelAssistantEnabled": false,
  "channelPublicIds": [],
  "preferencesEnabled": false,
  "hybridRetrievalEnabled": false,
  "userIds": "",
  "profileModelIds": {
    "report": "",
    "knowledge": "",
    "structured": ""
  }
}
```

这是接口草案，字段须在实施时加入专用服务的严格白名单。示例默认全部关闭，空用户/模型名单为不开放；不得把空值解释为所有人。trace/评估不作为新增业务权限开关。

- 新 Agent 报告、知识、分析仍受现有查询 Agent 总开关、用户/模型名单约束，新配置名单只能进一步收窄，不能扩大权限；依赖计划还要求原 planning 和领域草稿开关。
- 结构化输出只改变现有解析技术路径，不扩大资料读取权限；其开关关闭回原解析器，不强行关闭原有记账页面。
- 私人渠道 Profile 同时要求登录用户名单和绑定门槛；公开渠道 Profile 独立校验 channelAssistantEnabled、允许渠道集合 channelPublicIds 和模型能力/名单，空渠道集合关闭公开接入，不通过现有 identified 用户路由冒充登录。`userIds=*` 不能绕过群聊边界；未绑定公开用户使用专门 public principal，仅注册公开检索。
- 调度任务只按明确订阅及允许的用户运行；关闭报告新路径时按任务运行前的配置决定使用旧服务或停止，不能对停订用户继续发邮件。
- 旧配置缺失新增参数时使用“关闭新功能”的默认值；保存使用行锁和 revision，数据库未知未来字段保留，当前写请求拒绝未知字段。
- `SysConfig` 通用修改/删除入口同步保护新参数，权限沿用超级管理员或 `system:config:edit`。模型管理权限与私人数据权限保持分开。
- 一次请求在启动时读取旧/新参数的一致快照，跨线程传递不可变值；新功能开关不在每次工具调用中重新读出不同版本。

### 12.2 模型能力与资源预算

新增模型能力记录按 `(modelConfigId,configFingerprint,schemaVersion,capability)` 唯一，记录通过/失败/未验证、mode、validatedAt 和安全错误码。密钥、完整 endpoint 凭据不进入 fingerprint 明文或日志。模型编辑后 fingerprint 改变，旧验证不继续背书。

按 Profile 允许不同模型，依然使用数据库模型链的启用/降级顺序；模型切换必须重新满足 Profile 能力和白名单。已输出内容或已创建计划后不得静默切换模型重放任务。

引入每用户/每渠道速率、每模型并发、每日调用/token 预算；通过共享计数器或数据库预留/结算，不使用单实例内存计数宣称多实例有效。usage 未知时显示未知/估算，并以调用次数、输入长度、输出上限和时间限制兜底，不承诺精确费用硬限额。实际默认额度在 A0 的供应商基线完成后冻结。

## 13. 数据表与迁移草案

截至盘点基线，迁移目录最新为 V1.9.20。本文件不占用正式版本；实施前重新检查最大版本，按实际下一可用编号创建增量 Flyway 文件，不修改已应用迁移。

| 批次 | 拟新增/扩展表 | 关键字段、唯一键及用途 |
| --- | --- | --- |
| A0 | `px_ai_run` | id、actor_key、owner_id（公开渠道可空）、channel、request_key、input_hash、profile、session_id、turn_id、status、lease_owner/until、heartbeat、config/prompt/schema_version、model_id、deadline_at、payload_ref、result_ref、error_code、时间；唯一 `(actor_key,channel,request_key)` |
| A0 | `px_ai_run_span` | run_id、span_id、parent_span_id、kind=model/tool/compaction、safe_name、status、duration_ms、input/output_tokens、usage_source、cost_estimate、price_version；索引 run_id/create_time，不存原始参数正文 |
| A1 | `px_ai_report_run` | run_id、owner_id、period、start/end_date、compare_mode、report_type、sections/scopes、request_version、schedule_id、idempotency_key；唯一 owner/idempotency_key |
| A1 | `px_life_report_history` 扩展 + `px_ai_report_evidence` | history 增加可空 run_id/schema_version/evidence_manifest；run_id 非空时唯一；evidence 保存受限指标与来源版本/ID，不复制完整私密正文 |
| A1 | `px_ai_report_subscription`、`px_ai_report_delivery` | 订阅字段、允许范围、revision；delivery 含 report_id/channel/recipient_ref、status、lease、attempts、stable_message_id；唯一 report/channel/recipient |
| A2 | `px_ai_knowledge_document`、`px_ai_knowledge_chunk` | doc 唯一 scope/source_type/source_id；chunk 唯一 doc/ordinal/source_version；owner/visibility/source_version 与删除标志可筛选；文本索引按部署验证建立 |
| A2 | `px_ai_knowledge_outbox` | 领域类型/ID、目标版本、动作、status、lease、attempts/next_retry_at；同来源/版本/动作去重，支持版本乱序拒绝 |
| A0/A3 | `px_ai_model_capability` | 模型配置指纹、能力名、验证模式/状态/时间、Schema 版本；不记录凭据或探针原始答复 |
| A4 | `px_ai_plan_dependency` + `px_operation_step`/context 扩展 | 依赖边、稳定 step_key、协议版本、解析输入 hash；旧 V1 行允许为空并保留原执行路径 |
| A5 | `px_ai_channel_binding`、`px_ai_channel_event` | provider/external_subject 到系统用户绑定、状态和版本；event 唯一 provider/bot/event_id，记录回调处理及发送状态 |
| A6 | `px_ai_user_preference`、预览记录 | owner/namespace/key 唯一、revision、value、confirmed_at、expires_at、deleted_at；预览含 hash/有效期/确认状态；memoryVersion 按用户保存 |

这是逻辑字段与约束，不是最终 DDL。实施时统一 ID 长度/字符集、BIGINT 和字符串边界、JSON/LONGTEXT、索引字节数与外键策略，并与现有 Snowflake/UUID 和软删除规范对齐。request_key/idempotency_key 优先用固定长度 SHA-256，避免索引长度和凭据泄漏问题。

通用运行日志默认保留 30 天、指标聚合 90 天，具体期限可配置；小时任务分批清理过期租约和日志。报告历史沿用用户管理生命周期，证据元数据随报告保留；旧引用内容不为保留报告而绕过当前来源权限。私人索引和向量均视为私人数据副本，删除/权限变动有 tombstone 和清理回执。偏好删除保留最小版本墓碑，不继续保留旧 value。

### 13.1 升级兼容

1. 新表和可空列先部署迁移，旧应用读取仍可运行；无业务数据批量覆盖和名称推断回填。
2. 配置迁移只在参数不存在时初始化关闭值，不覆盖已保存设置。
3. history 旧行无 run/evidence 时仍可展示；V1 计划不要求存在依赖边；新 Schema 解析器不以旧行缺字段为异常。
4. 旧版管理端保存现有 `ai.agent.features` 不改变新参数；新页面分别校验两个 revision，失败保留当前输入。
5. A4 开放后，含依赖的新计划必须由支持 V2 的服务执行。回退旧二进制不能“猜测执行”，需关闭新计划创建，并由支持 V2 的版本处理/取消存量或进行明确版本阻断。

## 14. 前后端改造文件与任务拆分

以下相对路径均以仓库根为起点，`...` 为包路径缩写，不是文件系统中的真实目录。

| 批次 | 后端主要改造点 | 前端主要改造点 |
| --- | --- | --- |
| A0 | ai 新建 runtime/structured/observability/security 包；admin agent 装配与 `AiController` 事件适配；原会话/工具测试 | 复用现有聊天事件 reducer 和真实工具进度，兼容旧 SSE |
| A1 | `PxLifeReportController`、`LifeReportHandler`、`AiLifeReportTask`、`AiLifeReportDataServiceImpl`、报告 Mapper；记账/日记分析入口 | 定位现有 PC/移动报告、记账分析、日记分析页面，新增范围/对比/引用/追问和取消状态 |
| A2 | `PxKnowledgeSearchServiceImpl`、`PxCustomReplyServiceImpl`；新增来源 Adapter/索引/检索/引用服务 | 聊天引用列表、来源展开/失效提示、本人索引状态；公开与私人范围明显区分 |
| A3 | `IntentDetectionService`、`PxBookkeepingAiService`；模型能力验证 API | 原解析结果/缺失字段页面保持可用；模型配置显示验证结果，管理员可手动重测 |
| A4 | `AgentExtendedActions`、`AgentPlanTools`、`AgentPlanService`、`OperationPlanService`、`BookMutationTool` 和计划 Mapper | PC/移动 `ChatPlanCard`、`OperationPlans` 及共享 `operationPlanPresentation.js` 的依赖展示 |
| A5 | `PxWebhookEventService`、`PxDeepSeekServiceImpl`；身份/会话/回调去重与渠道适配 | 已登录管理端账号绑定和解绑；站内计划确认入口，不在群聊开放确认 |
| A6 | 偏好服务/Controller；Profile 上下文注入；压缩摘要/状态失效 | PC/移动个人 AI 设置中的确认、列表、编辑、删除和注入开关 |
| 全程 | `AiFeatureConfigService` 配套新 capabilities 服务、配置保留/保护、版本检查；Flyway | `FeatureSettings.vue` 增加新能力分区，普通用户不请求管理接口 |

建议每批独立提交“领域/契约 → 入口适配 → 前端 → 验收与部署说明”。只改正在实施的批次，不先建立全部空表、空接口和不可用按钮。现有业务工具方案保持完成状态，不能把本方案的新候选重新算作旧方案未完成。

## 15. 验收清单与运行方式

### 15.1 必须通过的功能与边界

| 编号 | 验收项 | 方法与证据 |
| --- | --- | --- |
| C01 | 原生活助手、26类读取目录及34类草稿无回归 | 复跑现有相关套件，记录执行/跳过数；不能只编译 |
| C02 | 三个报告入口同条件同口径、只落库一次 | 固定时钟与相同 SQL fixture；页面/聊天/任务比较结构化指标和 history/run 唯一键 |
| C03 | 周/月/年、跨月、闰年及零分母正确 | 参数化时区/自然周期测试；大数据量汇总与独立 SQL 对账 |
| C04 | 报告取消、超时、断线不落半份成功历史 | HTTP/SSE fixture、取消传播、查询 run 终态；旧客户端 data/DONE 契约 |
| C05 | 邮件失败只重试投递、不重新生成报告 | fake channel 模拟超时/回执丢失；多实例租约竞争；不对真实邮箱测试 |
| C06 | 知识检索和展开均不能越权 | 两隔离用户、公开转私有、删除/转移、父书籍失效、缓存命中和索引延迟场景 |
| C07 | 中文召回、引用、无证据与正文注入有效 | 固定评估集、中文短语/同义词、恶意网页参考文本；引用必须属于真实授权集合 |
| C08 | 结构化输出不绕过业务校验 | 非法金额、未知字段、外部用户 ID、失效账户、无效分类、超量批次；供应商 native/tools 两种路径 |
| C09 | V2 依赖无环、无错类型、无任意表达式 | 校验层测试；真实 Mapper 验证第一期新书→摘录；旧 V1 回归 |
| C10 | 依赖执行崩溃与重试无重复创建 | 在父业务提交/回执恢复/子执行前注入故障；两个请求同时确认，核对书籍/摘录数量和回执 |
| C11 | 渠道身份和会话隔离 | 签名失败、重复事件、伪造绑定、解绑、跨群/私聊、未绑定用户、已绑定管理员在群内访问私人资料 |
| C12 | 偏好必须确认、删除后不再自动注入 | 重复确认、revision 冲突、过期、跨用户、缓存、已压缩会话重建；人工检查无旧系统注入 |
| C13 | 配置即时生效与旧客户端兼容 | 两实例新请求读取；在途请求固定；未知字段保护、参数通用接口防绕过；旧表单保存不清新字段 |
| C14 | PC/移动 Web 可完成完整流程 | 浏览器自动化覆盖报告追问、引用打开、计划依赖、偏好确认删除、失败重试；无横向溢出 |
| C15 | 迁移和回退 | 临时 MySQL 应用完整迁移、已有数据/索引对比、旧 V1 可用性、新 V2 执行版本阻断 |
| C16 | 指标与成本可解释 | 对照模型 fixture 的 usage、重试/压缩、unknown、供应商异常；不记录原始私密正文或推理 |

### 15.2 建议测试分层

- 单元/契约：Profile 工具选择、DTO/Schema、引用/依赖校验、日期、状态机、预算、版本与事件映射。
- 隔离 MySQL：来源 ACL、索引 outbox、报告/发送去重、计划恢复、偏好版本、真实 Mapper 与迁移。只允许显式测试 URL 与专用测试库，不能用生产库作测试夹具。
- ReAct HTTP/SSE fixture：真实 SDK 模型请求与工具回调循环，验证嵌套 Schema、结构化输出、断线取消、超时及错误；模型回调不能替代领域持久化测试。
- 真实供应商：逐个已启用模型验证 Profile 和完整输出 Schema；使用合成来源和内存/测试库回调，不读取私人数据，不生成真实业务计划，不发送真实消息。
- 前端：既有 Node 契约、定向 ESLint、Vite/PWA 构建和 Playwright PC/移动双项目。只有文档变更时不运行全业务测试并伪称功能已验收。

### 15.3 命令模板

```bash
# 新增测试类名为拟议名称；实施落地后按实际命名替换。
# PNKX_TEST_MYSQL_URL 必须指向临时实例的专用测试库。
mvn -f pnkx-admin/pom.xml -pl pnkx-admin -am \
  '-Dtest=Agent*Test,Report*Test,Knowledge*Test,Structured*Test,DependentPlan*Test,ChannelAssistant*Test,AiPreference*Test' \
  -Dsurefire.failIfNoSpecifiedTests=false package

# 在 pnkx-ui 下
npm run test:unit
npm run build
npx playwright test tests/e2e/<本批实际新增场景>.spec.mjs
```

使用 JDK 21。上述命令是实施模板，不是本次已执行记录；新增测试类不能尚不存在就把“无匹配测试”算作通过。完整门槛还包括原 AiClient/协议/降级、意图、计划和业务工具相关回归，具体列表随批次写入验收报告。

## 16. 灰度发布、失败回退与交付状态

### 16.1 每批发布顺序

1. 锁定接口、评估样例和迁移编号，完成隔离验证；记录 commit、实际测试数量、未测项与供应商探测结果。
2. 前后端兼容版本部署，Flyway 应用新表/可空列，所有新开关保持关闭；不自动注册发送任务或批量索引私人资料。
3. 用限定用户和已验证模型开放单个 Profile，核对来源引用、错误、用量和耗时。影子评估仅对用户授权数据进行，默认优先使用合成数据；不静默增加一份私人模型请求和费用。
4. 用两个真实隔离账号/共享空间角色做业务验收；报告发送由用户主动订阅后测试，知识检索先公开再本人范围，依赖计划最后开放。
5. 记录有业务效果的结果及回退决定，再扩大用户范围；Jpom 构建沿用用户手动触发的约定。

### 16.2 回退矩阵

| 功能 | 首选回退 | 存量处理 |
| --- | --- | --- |
| 报告/分析 | 关闭对应 Profile，回旧单次模型生成入口 | 完整历史保留；未完成 run 取消/终止；停订和来源权限不因回退失效 |
| 知识问答 | 关闭新问答，回现有公开知识/精确规则 | 私人索引停止新查询；不将私人问题转发给公开机器人；旧引用仍鉴权 |
| 结构化解析 | 关闭新适配，回旧解析器 | 已确认业务结果不重放；不自动把同一输入再记一笔账 |
| 依赖计划 | 停止生成 V2，保留支持 V2 的执行/取消服务 | 不用旧 V1 执行器猜测 refs；已有成功父步骤不自动删除 |
| 渠道助手 | 回原公开回复链路 | 新会话与旧 Redis 分开，不把私人状态导回群聊；已发送消息不重复 |
| 长期偏好 | 停止自动注入，保留本人管理入口 | 已删除值保持 tombstone，不因关闭/重启恢复 |

通用回退保留表和审计；不通过清空计划、证据、绑定或偏好版本解决兼容问题。不在有未处理 V2 计划时直接回退到不认识协议的二进制。

### 16.3 逐批完成标准

每批须同时满足：已实现约定范围、相关旧回归通过、对应 C 编号逐项登记、PC/移动 Web 验证、模型探针、迁移演练、部署与回退说明更新。代码完成、本地验证、推送、发布、真实账号验收分别登记，不合并成一句“全部完成”。

| 项目 | 当前状态 |
| --- | --- |
| 本方案 A0–A6 与 A2b | 首批（A0 + A3.0 + A1 核心）已实施，见下方实施记录；A2/A4/A5/A6/A2b 仍未实施 |
| 接口/数据库/配置示例 | V1.9.21 已创建首批表与 `ai.agent.capabilities` 初始化；报告运行 API 已实现 |
| 代码测试 | 已执行：运行契约/周期口径/证据渲染单测、Agent*/Report* 存量回归、pnkx-ui 构建；隔离 MySQL 迁移演练与真实供应商探针未执行 |
| 模型探针、迁移演练 | 未执行；引用旧方案成绩不作为新方案通过证据 |
| 文档检查 | 本地相对链接、源码引用和格式检查，结果在本次交付说明记录 |
| 首个建议开发范围 | A0 最小运行契约/追踪 + A3 最小结构化适配 + A1 报告统一；本批交付即此范围，其余独立批次 |

## 16.4 首批实施记录（2026-12-10，ZCode）

范围对应第 18 节 A0.1–A0.3、A3.0、A1.1–A1.4 的代码落地：

- **A0 运行层**：`pnkx-ai` 新增 `runtime`（AgentRunRequest/AgentRunResult/AgentProfile/AgentProfileRegistry/AgentRuntime/AgentScopeRuntime/RunExecution/AiRunRegistry/AiRunEvent/AgentBudget）、`security`（AiExecutionPrincipal/AiContextFactory）、`observability`（AgentRunObserver/UsageCollector）、`structured`（StructuredAiService/OutputSchemaRegistry/AgentScopeStructuredService/StructuredOutputException）。`LifeAssistantAgent.run` 改为委托 `AgentRuntime.executePrepared`，路由、计划、会话绑定与回执不变；持久层不可用时按无追踪运行降级，不阻断业务。
- **A3.0**：`AgentScopeStructuredService` 使用锁定 2.0.5 的 `ReActAgent.call(List<Msg>, Class, RuntimeContext)`（native `response_format` 与合成 `generate_response` 工具路径由 SDK 分流），最多一次结构修复；`report.v1` 在装配期注册到 `OutputSchemaRegistry`。真实供应商合成探针未执行，属 A3 后续验收项。
- **A1 报告统一**：life 模块新增 `ReportPeriodResolver`（兼容旧 week/month/year 语义、SAME_ELAPSED/FULL_PREVIOUS、零分母增长率返回原因）、`ReportQueryService`（BigDecimal 精确统计 + 证据签发；生理期数据不再进入新报告输入）、`ReportGenerationPort`；admin `AgentReportApplicationService` 统一三入口（HTTP `/lifeReport/runs` API、聊天 Handler、定时任务订阅路径），生成完整且占位符全部命中已签发证据后才单事务落库（history+evidence+report_run+delivery outbox），失败/取消不落半份报告；旧 `/stream` 在新路径未开启或失败时保持原实现。
- **配置**：`ai.agent.capabilities` 独立 revision/8192 上限/未知字段写拒绝，读写经 `toConfig` 同形布局（读写不一致曾导致保存被拒，已修复并加布局回归测试）；SysConfig 通用入口同步保护；功能配置页新增扩展能力分区。报告订阅闭环：`ReportSubscriptionPort` + `/lifeReport/subscription` GET/PUT（owner 从登录取得、revision 冲突拒绝、投递开关独立于订阅开关），PC 报告页新增订阅卡片；任务路径只在订阅显式启用时生成，发送前重验订阅，停订立即停止生成与发送。
- **A3 解析迁移（2026-12-10 续）**：`intent.v1`/`bookkeeping.single.v1`/`bookkeeping.batch.v1` 注册进 `OutputSchemaRegistry`；`IntentDetectionService` 结构化分支（意图不在枚举内回退、AI=chat 保留关键词覆盖、失败回原解析路径）；`PxBookkeepingAiService.aiParse/aiBatchParse` 结构化分支（金额最多两位小数不改 0、候选分类/账户归属校验、无效候选置空标记 needsReview 不回传模型重挑、payTime 缺省当前时间、批量超 50 项拒绝拆分、SSE 透传路径不变）；门控 `StructuredParseGate`（admin 实现：structuredEnabled ∧ 旧 readOnly ∧ 双名单），关闭/失败/未装配一律回原解析器。真实供应商探针仍未执行。
- **A1 专题分析（2026-12-10 续）**：`AgentAnalysisApplicationService` 统一记账/日记分析——记账走 `ReportQueryService` 精确统计（证据表为唯一数值来源，替代全量明细灌 prompt）；日记样本显式标注总数/样本数/未覆盖说明；`analysisEnabled` + 名单门控在 controller 层分支，关闭或失败回原入口，SSE 协议不变。isAll=true 语义为当年范围（输出明示起止）。
- **收尾功能（2026-12-10 续）**：模型能力验证 API（`/aiModel/capability/{id}` GET 列表 + `/probe` 合成探测，凭据不入指纹，编辑后指纹失效需重测）+ 模型卡“验证结构化”按钮与状态标签；“帮我记住”意图（preference_save 关键词 + AiPreferenceSaveHandler，只生成预览指引管理页确认，键由一次轻量 LLM 抽取并按 ALLOWED_KEYS 校验，失败回退默认键）；report.format 偏好注入报告生成与追问 prompt；渠道回调接入（vocechat eventId 原子去重；账单分析指令守卫——仅私聊且发送者绑定为博主本人时执行，群聊/未绑定拒绝并指引绑定）；前端知识问答页（PC `/user/aiKnowledge` + 移动 `ai/knowledge`，SSE 消费 + citation 展示 + 来源原文重验打开）与 AI 配置页入口。
- **A2b 向量混合检索（2026-12-10 续）**：Flyway V1.9.26（向量表含 dims/model/index_version，唯一键含版本禁止混写）；ai 模块 EmbeddingProvider SPI（独立能力配置，不把聊天模型 URL 当 embedding 接口）+ chat OpenAiCompatibleEmbeddingProvider（sys_config ai.knowledge.embedding JSON 配置 baseUrl/apiKey/model/dims，缺失即降级，密钥不进日志）；KnowledgeVectorService（文本索引后补齐向量失败不阻断、文档删除联动、scope 先过滤、每来源 ≤3 块、余弦排序）；检索混合模式（hybridRetrievalEnabled 门控 + 提供方可用才启用）——RRF 排序融合去重（k=60，不直接相加不同量纲分数），融合后再做读取路径实时重验；向量不可用降级纯文本路径。单测：余弦/JSON 反序列化/不可用降级/Hit 结构。真实 embedding 端点的批量与成本未测量——配置后由探针实测。
- **A5 渠道助手核心（2026-12-10 续）**：Flyway `V1.9.25__ai_channel_assistant.sql`（绑定/绑定码/事件三表）；`ChannelBindingService`（一次性 10 分钟绑定码只存哈希、错误 5 次限流、绑定/解绑/身份解析、provider/bot/room/sender/thread 会话键）；`ChannelEventDedup`（provider/bot/eventId 唯一原子去重 + 回复状态标记）；`ChannelAssistantService`（首期渠道路由：群聊/未绑定仅公开知识来源，绑定用户私聊公开+本人来源，未命中返回安全简短答案与站内入口）；`/ai/channel/bindings` 管理端绑定 API（生成码/列表/解绑）。**回调实际接入未完成**：PxWebhookEventService 的群/私聊判定语义依赖真实渠道字段，在渠道联调前不做臆造接入；channelAssistantEnabled 开关生效于接入后路由。绑定管理端 API 已可测，渠道侧确认流程待真实渠道联调。
- **A2 知识问答第一期（2026-12-10 续）**：Flyway `V1.9.24__ai_knowledge.sql`（document/chunk/outbox 三表）；chat 模块 `knowledge` 包——`KnowledgeSourceAdapters`（首期三来源：公开已发布文章/本人未删笔记/本人有效摘录含父书校验；日记、药箱、财务、共享空间不在注册表永不入索引）、`KnowledgeIndexService`（清洗分块 600–1000 字/重叠 120、每来源 ≤200 块/200KB 超量截断标记、sourceVersion 幂等）、`KnowledgeOutboxService`（领域事务 BEFORE_COMMIT 同事务写 outbox + 同步索引，失败保留 pending 由 `retryPending()` worker 重试；`KnowledgeIndexGate` 门控默认不索引）、`KnowledgeRetrievalService`（scope 先过滤再召回、转义参数化 LIKE + 中文 2-gram、候选 ≤30/每来源 ≤3/摘要 500/topK 8、**读取路径逐条实时重验来源**——转私有/删除立即拒绝）、`KnowledgeCitationService`（HMAC 签名 citationId 不可伪造、展开时重验）、`KnowledgeProfile`（knowledge_search/knowledge_detail 只读工具，检索 ≤2 次改写，引用请求作用域收集）；`/ai/knowledge/ask`（SSE AiRunEvent 协议 + citation 事件，knowledgeEnabled + 名单门控）与 `/ai/knowledge/citations/{id}`；领域事件挂钩（笔记/摘录/文章写入与删除发布 KnowledgeSourceChangedEvent，chat 事务监听器承接）。集成验证（独立 schema 真实 MySQL）：跨用户隔离、公开转私有即失效、删除即失效、父书删除摘录失效、引用签名不可伪造、中文召回与展开（KnowledgeRetrievalIntegrationTest 4/4）+ 分块单测（4/4）。前端聊天引用消费页未做（API 与事件协议已备）；A2b 向量检索按评估决定。
- **A4 依赖计划 V2（2026-12-10 续）**：Flyway `V1.9.23__ai_plan_dependency.sql`（依赖边表含快照输出/注入字段声明 + step 表 step_key/execution_input_hash + context 协议版本列）；`AgentPlanV2Protocol` 专用校验（schemaVersion=2、stepKey 唯一、声明顺序即执行顺序、自引用/向后引用/未注册边/类型不匹配/input+refs 冲突/预解析 ID 与快照全部拒绝、≤10 步、深度 ≤3）；首期注册边仅 `book.create.sourceId → book.excerpt.create.bookId`（父回执 afterHash → 子 bookHash）；执行时 `resolveDependencies` 在步骤事务内锁定父行、注入回执 ID 与指纹，父未成功即 blocked（不调用领域工具）；幂等键改为 `planId:stepKey`（V1 保持 planId:stepNumber）；`prepare_dependent_plan`/`revise_dependent_plan` 独立工具（dependentPlansEnabled + planning + reading 域门控），V1 工具不变。真实 MySQL 集成验证：全链路一次落库、重复确认零重复创建、父失败子不执行且修复后可重试、两步之间外部修改被指纹校验拒绝（DependentPlanExecutionTest 4/4）+ V1 回归（OperationPlanIntegrationTest 5/5）。
- **A6 显式长期偏好（2026-12-10 续）**：Flyway `V1.9.22__ai_user_preference.sql`（偏好表含墓碑列、预览表、per-user memoryVersion）；ai 模块 `UserAiPreferenceService`——首期键白名单（diet.taste/diet.dislike/reading.goal/response.length/report.format），值 ≤200 字，revision 防覆盖，删除写墓碑（值清空）并递增 memoryVersion，过期不自动恢复，注入只取本人未过期未删除键（≤20 条/2000 字符）；`/ai/preferences` GET/PUT/DELETE + `/previews` + `/previews/{id}/confirm`（确认幂等、15 分钟有效期）+ `/injection/{enabled}`（关闭只停注入不删除）；`LifeAssistantAgent` 注入块标注「用户确认偏好、当前请求优先、不能授权」，只在运行时拼 prompt 不进会话状态（删除后旧会话自然不再注入）。PC `/user/aiPreference` 静态路由页 + 移动端 `mine/ai-preference`（设置页入口）。"帮我记住…"聊天预览生成属后续接入（预览 API 已备）。
- **兼容回退**：默认配置（新开关关闭）下三入口行为与升级前一致；`px_life_report_history` 旧行无 run/证据时正常展示且追问被明确拒绝。
- **未完成（后续批次/验收）**：报告评估集与 C 编号逐项登记、真实模型探针（含 intent/bookkeeping Schema 的 native/tools 两路径）、SSE 事件流的前端消费（本批前端使用轮询终态）、报告 `/stream` 兼容路径断开不取消服务端运行（旧行为保留）。
- **迁移演练（2026-12-10 降级形态）**：本机无专用 MySQL 实例、开发库为远程库不可作夹具，改用一次性 Docker MySQL 8.4（容器已销毁、无数据留存）：建最小前置表后完整应用 V1.9.21，验证 7 张新表、history 可空列与 run_id 唯一键、capabilities 参数只初始化一次且 JSON 合法默认全关、`(actor_key,channel,request_key)` 与 `(owner_id,idempotency_key)` 唯一键拒绝重复。未覆盖对完整基线 schema 的冲突检查，需在部署前对预发库补一次完整演练。
- **验证环境备注**：本机 PATH 默认 JDK 26 会导致 Mockito/ByteBuddy 无法代理（Byte Buddy 官方支持到 Java 23），后端测试必须用 JDK 21（本机 `ms-21.0.11`）运行，与第 15.3 节要求一致。
- **装配备注**：`LifeAssistantAgent` 存在双构造器（生产 4 参 + 既有单测 2 参），生产构造器必须保持 `@Autowired` 标注，否则 Spring 回退无参构造导致启动失败（2026-12-10 启动实测暴露，已修复）。

## 17. 官方依据与版本核对

- [AgentScope Java Agent 文档](https://github.com/agentscope-ai/agentscope-java/blob/main/docs/v2/en/docs/building-blocks/agent.md)：Agent、RuntimeContext、结构化输出、状态和事件能力的概念依据。文档为移动主分支，不作为锁定 2.0.5 API 全部兼容的承诺。
- [AgentScope Java FAQ](https://github.com/agentscope-ai/agentscope-java/blob/main/docs/v2/en/docs/others/faq.md)：RAG/长期记忆相关基础抽象存在，但知识库和 Reader 等仍需核对完成度；本方案将索引和偏好生命周期留在应用层。
- 本机已有 2.0.5 sources 核对到 ReActAgent 的结构化 `call(List<Msg>, Class<?>, RuntimeContext)`、`streamEvents` 和 MiddlewareBase 相关使用；正式实施仍必须使用当前 Maven 锁定依赖编译和真实供应商合成验证，不引用 Python SDK 同名能力替代 Java 实现。

所有上限、默认关闭策略、Schema 和批次均为本方案的设计选择；实际变更需随实现及验收证据更新本文件。

## 18. 首批可执行任务清单与源码入口

以下清单全部为待办。首批范围止于报告/专题分析统一，不顺带开启知识索引、V2 计划、渠道或偏好。

- [ ] A0.1：固定现有行为和接口样例，建立原方案相关测试列表及 SQL fixture；记录旧报告的日期、统计、敏感字段和失败行为。
- [ ] A0.2：在 ai 定义 principal/Profile/运行结果/事件契约，编写模块装配测试；让原 LifeAssistantAgent 委托运行层而保持现有确认和会话机制。
- [ ] A0.3：接入 runId、用量观察器和最小模型能力记录；确认事件流与最终结果不会双重调用模型，错误/取消只收尾一次。
- [ ] A3.0：实现 StructuredAiService 最小版本，只接报告 Schema；用两个已验证端点的合成探针确认 DTO/工具响应，完整解析迁移留 A3。
- [ ] A1.1：实现 ReportPeriodResolver/ReportQueryService，把报告中的 double 汇总替换为精确金额；建立同期比较和 evidence registry。
- [ ] A1.2：实现 ReportGenerationPort 和报告 Profile，先接 HTTP，再接聊天，最后接关闭状态的任务订阅/投递 outbox；任务默认不实发。
- [ ] A1.3：补齐 run/history/evidence 幂等和权限重验；旧 history 与 GET stream 兼容，支持报告取消/失败恢复。
- [ ] A1.4：PC/移动 Web 加范围口径、引用、追问和运行状态，更新功能配置区；失败后保留用户选择。
- [ ] A1.5：逐项完成 C01–C05、C08、C13–C16 和报告评估，给出提交、实际数量、截图、未测项与迁移/回退说明，再进入发布验收。

| 当前源码入口（核对基线存在） | 后续使用 |
| --- | --- |
| [AiClient](../pnkx-admin/pnkx-ai/src/main/java/com/pnkx/ai/AiClient.java) / [AiRequestContext](../pnkx-admin/pnkx-ai/src/main/java/com/pnkx/ai/AiRequestContext.java) | 模型适配、缓存/预算边界和上下文基础 |
| [LifeAssistantAgent](../pnkx-admin/pnkx-admin/src/main/java/com/pnkx/web/service/agent/LifeAssistantAgent.java) / [AgentConversationService](../pnkx-admin/pnkx-admin/src/main/java/com/pnkx/web/service/agent/AgentConversationService.java) | 现有 SDK 调用与会话权威，先包装再渐进收敛 |
| [报告 HTTP](../pnkx-admin/pnkx-admin/src/main/java/com/pnkx/web/controller/life/PxLifeReportController.java) / [报告聊天](../pnkx-admin/pnkx-admin/src/main/java/com/pnkx/web/service/intent/LifeReportHandler.java) / [报告任务](../pnkx-admin/pnkx-quartz/src/main/java/com/pnkx/quartz/task/AiLifeReportTask.java) | 三入口统一 |
| [报告数据服务](../pnkx-admin/pnkx-life/src/main/java/com/pnkx/life/service/impl/AiLifeReportDataServiceImpl.java) | 日期、统计、敏感字段选择与证据 |
| [记账解析/分析](../pnkx-admin/pnkx-life/src/main/java/com/pnkx/life/service/impl/PxBookkeepingAiService.java) / [意图识别](../pnkx-admin/pnkx-admin/src/main/java/com/pnkx/web/service/intent/IntentDetectionService.java) | 结构化适配与领域校验 |
| [知识检索](../pnkx-admin/pnkx-chat/src/main/java/com/pnkx/chat/service/impl/PxKnowledgeSearchServiceImpl.java) | 旧公开检索兼容、索引/引用服务接入 |
| [计划准备](../pnkx-admin/pnkx-admin/src/main/java/com/pnkx/web/service/agent/AgentPlanService.java) / [计划执行](../pnkx-admin/pnkx-admin/src/main/java/com/pnkx/web/service/operation/OperationPlanService.java) | V2 依赖与 V1 兼容，不能被 SDK 确认流取代 |
| [渠道事件](../pnkx-admin/pnkx-chat/src/main/java/com/pnkx/chat/service/impl/PxWebhookEventService.java) / [机器人回复](../pnkx-admin/pnkx-chat/src/main/java/com/pnkx/chat/service/impl/PxDeepSeekServiceImpl.java) | 绑定、渠道会话与公开/私人 Profile 分离 |
| [功能配置](../pnkx-admin/pnkx-admin/src/main/java/com/pnkx/web/service/agent/AiFeatureConfigService.java) | 新参数服务与原开关、版本及权限衔接 |
