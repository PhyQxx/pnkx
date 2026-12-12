# Pnkx 架构收敛、技术债修复与工程治理实施方案

- **编写日期**：2026-12-11
- **适用版本**：v3.3.0 → v3.4.0
- **关联文档**：`code/docs/AGENTSCOPE_NEXT_PHASE_PLAN.md`、`code/docs/DEPLOY.md`、`code/.github/workflows/ci.yml`
- **文档定位**：本文档面向直接开发与工程落地，所有改造项均基于当前仓库实际代码、依赖与配置盘点，提供精确的文件定位、改造方案、实施步骤与验收标准。

---

## 总览与优先级矩阵

| 编号 | 类别 | 任务项 | 优先级 | 预估工作量 | 核心收益 |
|---|---|---|---|---|---|
| TD-01 | AI 架构收口 | 普通聊天收敛至 `AgentScopeRuntime`（`ChatProfile` + `text-delta`） | P0 | 1.5–2 天 | 消除双轨运行维护成本，统一全链路观测与预算控制 |
| TD-02 | AI 闭环与观测 | `embedding` 探针验证 + A2b 召回评估 + AI 成本/耗时观测看板 | P1 | 2–3 天 | 量化 AI 调用成本与响应耗时，打通检索质量评估闭环 |
| TD-03 | AI 安全边界 | 敏感域（日记/药箱）知识索引隔离设计（预留架构） | P2 | 设计 0.5 天 | 防止个人隐私数据在通用 RAG 检索中越权泄露 |
| TD-04 | 后台前端收敛 | 统一 Markdown 渲染器并修复未脱敏 XSS 隐患（`marked` / `x-markdown-vue`） | P0 | 0.5–1 天 | 修复潜在 XSS 漏洞，减少打包体积 |
| TD-05 | 后台前端收敛 | 规范富文本/Markdown 编辑器边界、`video.js` 升级、`vuex` → `pinia` 迁移规划 | P2 | 3–5 天 | 降低依赖冲突与长期维护成本 |
| TD-06 | 前台与移动端 | `pnkx-client` Node 基线统一与 Nuxt `3.2.2` → `3.13+` 升级 | P1 | 1–1.5 天 | 修复早期 Nuxt 版本安全与构建性能问题，统一环境基线 |
| TD-07 | 前台与移动端 | `pnkx-uniapp` 与 `pnkx-ui` 跨端 API 契约同步机制 | P2 | 1 天 | 避免 Vue 2 / Vue 3 技术代差导致的接口静默漂移 |
| TD-08 | 后端依赖清理 | 移除 `commons-fileupload:1.5`（改造 `InvalidExtensionException`） | P1 | 0.5 天 | 彻底脱离 `javax.servlet` 遗留依赖 |
| TD-09 | 后端依赖清理 | 统一 JSON 序列化规范（收敛 `com.alibaba.fastjson` 1.x 兼容包） | P2 | 2–3 天 | 消除 `fastjson` / `fastjson2` / `Jackson` 混用导致的注解失效风险 |
| GOV-01 | 工作区治理 | 清理根目录及 `code/` 下的备份文件、异常路径与 AI 工具残留目录 | P0 | 0.5 天 | 消除误操作风险，提升检索与构建效率 |
| GOV-02 | 版本号统一 | 对齐全端版本号至 `3.4.0` | P0 | 0.2 天 | 保证文档、后端配置、前端包版本一致 |
| GOV-03 | CI 门禁补齐 | `pnkx-client` 补充 Lint/Typecheck，后端引入 Testcontainers Flyway 验证 | P1 | 1–1.5 天 | 拦截 SSR 类型错误与 SQL 迁移脚本隐性语法问题 |

---

## 一、架构与技术债收敛

### 1.1 AI 链路收口与未完成项推进

#### TD-01：普通聊天收敛至 `AgentScopeRuntime`（`ChatProfile` + `text-delta`）

**现状定位**
- `code/pnkx-admin/pnkx-admin/src/main/java/com/pnkx/web/service/intent/ChatHandler.java` 仍直接调用 `aiClient.chatStream(...)` 并通过 `IntentHandler.writeSse(out, text)` 手动输出纯文本块与 `[DONE]`。
- `PxClientController.java`（第 57、78 行）和 `AiController.java`（第 227–229 行）均路由至 `ChatHandler`，导致普通对话绕过了 `AgentScopeRuntime`、`AiRunRegistry`、`UsageCollector` 与 `PxAiRun` / `PxAiRunSpan` 持久化链路。
- `code/pnkx-admin/pnkx-ai/src/main/java/com/pnkx/ai/runtime/AiRunEvent.java` 当前仅允许事件类型：`run-start`、`tool-start`、`tool-end`、`citation`、`section`、`plan`、`result`、`error`、`done`，缺少流式增量文本事件。

**具体改造方案**

1. **扩展 `AiRunEvent` 协议**（文件：`pnkx-ai/.../runtime/AiRunEvent.java`）
   - 新增常量与白名单校验：
     ```java
     public static final String TEXT_DELTA = "text-delta";

     private static final Set<String> ALLOWED = Set.of(
             RUN_START, TEXT_DELTA, TOOL_START, TOOL_END, CITATION, SECTION, PLAN, RESULT, ERROR, DONE);
     ```
   - 约定 `TEXT_DELTA` 的 `data` 载荷结构：`{"text": "<增量文本片段>"}`。

2. **增强 `AgentScopeRuntime` 流式透出能力**（文件：`pnkx-ai/.../runtime/AgentScopeRuntime.java`）
   - 在 `AgentProfile` 中增加配置字段 `boolean streamTextDelta`（或根据调用方是否传入 `Consumer<AiRunEvent>` / `FluxSink` 决定是否发射 `TEXT_DELTA`）。
   - 当 Agent 为无工具纯对话模式（`tools.isEmpty()` 且开启流式）时，订阅模型流式响应，每收到非空 `TextBlock` 即通过事件回调发射 `AiRunEvent.of(runId, seq.incrementAndGet(), AiRunEvent.TEXT_DELTA, json)`，最终仍发射 `RESULT` 与 `DONE`，确保 `PxAiRun` 与 `UsageCollector` 完整记录 token 消耗与耗时。

3. **注册 `ChatProfile`**（位置：`pnkx-admin` 的 AI Profile 装配包中，参考现有 `KnowledgeProfile` / `LifeAssistantAgent`）
   - 注册 `key = "chat"` 的 `AgentProfile` Bean，配置为：`tools = List.of()`、`maxIters = 1`、`maxToolCalls = 0`、`streamTextDelta = true`。
   - 复用 `AgentProfileRegistry`（自动通过 `List<AgentProfile>` 注入校验唯一性）。

4. **重构 `ChatHandler` 并保持前端 SSE 兼容**
   - `ChatHandler.handle(...)` 改为构造 `AgentRunRequest`（`profileKey = "chat"`，携带 `systemPrompt`、`historyMessages`、`modelId` 与 `AiExecutionPrincipal`）并交由 `AgentRuntime` 执行。
   - **兼容策略**：
     - 若前端请求的是旧版纯文本 SSE（如 `PxClientController` 博客前台），在事件监听器中仅将 `TEXT_DELTA` 的 `data.getString("text")` 写入 `IntentHandler.writeSse(out, text)`，收到 `DONE` 时写入 `[DONE]`；
     - 若前端请求的是新版结构化事件流，则直接输出序列化后的 `AiRunEvent` JSON。
   - 改造完成后，**博客前台与管理后台普通对话均纳入 `PxAiRun` 审计与预算管控**。

**验收标准**
- `ChatHandler` 不再直接依赖 `AiClient.chatStream`；
- 普通对话请求可在数据库 `px_ai_run` 表中查到对应 `profile = 'chat'` 的运行记录与 token 用量；
- 新增单元测试覆盖 `AiRunEvent.TEXT_DELTA` 序列化与 `ChatProfile` 注册校验，旧有 `AiControllerTest` 与前台 SSE 对话功能正常。

---

#### TD-02：`embedding` 探针验证、A2b 召回评估与 AI 观测看板

**现状定位**
- 后端已有 `PxAiRunMapper`、`PxAiRunSpanMapper`、`UsageCollector`（`pnkx-ai` 模块）及 `V1.9.21__ai_runtime_and_report.sql`、`V1.9.26__ai_knowledge_vector.sql` 表结构。
- `AGENTSCOPE_NEXT_PHASE_PLAN.md` 中“embedding 端点探针”与“A2b 召回评估”仍标记为待配置/待评估；管理后台缺少可视化的 Token 消耗、成本估算与耗时监控界面。

**具体改造方案**

1. **Embedding 端点探针接口与配置自检**
   - 在 `EmbeddingProvider` 实现类中增加 `healthCheck()` 方法（使用短文本 `"ping"` 请求向量端点，校验 HTTP 200 与返回向量维度 `> 0`）。
   - 在知识库管理 Controller 中暴露管理端接口 `GET /ai/knowledge/embedding-probe`（配合 `@PreAuthorize("@ss.hasPermi('ai:knowledge:query')")`），返回端点连通性、延迟（ms）、向量维度及当前未向量化分块数（复用 `/ai/knowledge/vector-coverage` 逻辑）。

2. **A2b 召回率评估脚本/测试集**
   - 在 `pnkx-admin/src/test/resources/ai-eval/` 下建立 20–30 条典型中文查询样本集 `knowledge-eval-cases.json`（包含标题命中、同义改写、长尾关键词三类），每条包含 `query` 与期望命中的 `expectedSourceIds`。
   - 编写可按需触发的评估测试（使用 `@Tag("manual-eval")` 避免阻塞 CI），对比“纯 LIKE 检索”与“混合向量（A2b）检索”的 `Recall@5` 与 `MRR` 指标。

3. **AI 运行观测看板（后端聚合接口 + `pnkx-ui` 页面）**
   - **后端**：新增 `PxAiObservabilityController`（路径 `/ai/observability/**`），基于 `px_ai_run` 与 `px_ai_run_span` 提供：
     - `GET /ai/observability/summary?days=7`：按天统计总调用次数、成功率、输入/输出 Token 总量、P50/P95 耗时；
     - `GET /ai/observability/by-profile`：按 `profile_key`（如 `life-assistant`、`knowledge`、`chat`）聚合调用分布与平均耗时；
     - `GET /ai/observability/recent-errors`：分页查询近期失败的 `run_id`、错误信息与关联 Span。
   - **前端（`pnkx-ui`）**：在「AI 配置」菜单下新增「运行观测」Tab 或独立页面 `src/views/px/ai/observability/index.vue`，使用已安装的 `echarts` 渲染 Token 趋势折线图与 Profile 调用饼图。

**验收标准**
- 管理端可一键探测 Embedding 服务连通性与向量覆盖率；
- 观测看板可正常展示近 7 天/30 天 AI 调用量、Token 消耗、P95 延迟及失败明细。

---

#### TD-03：敏感域（日记/药箱）知识索引隔离设计

**现状定位**
- `AGENTSCOPE_NEXT_PHASE_PLAN.md` 明确将“日记/药箱内容入知识索引”列为不做清单（因涉及高度敏感个人隐私与健康数据）。

**后续演进设计规范（实施前必须满足）**
1. **表结构与作用域隔离**：在 `px_ai_knowledge_chunk` 中严格区分 `scope`（现有 `public` / `user`），新增 `sensitive_domain`（如 `diary`、`medicine`），默认检索 SQL **显式过滤 `sensitive_domain IS NULL`**。
2. **显式授权开关**：在 `UserAiPreferenceService` 中新增偏好键 `knowledge.sensitive.diary.enabled` 与 `knowledge.sensitive.medicine.enabled`（默认 `false`），仅当用户主动开启且当前请求为本人鉴权态（`AiExecutionPrincipal.userId` 严格匹配）时才允许挂载检索。
3. **落盘脱敏/加密**：敏感域文本块在写入向量表或日志前禁止明文打印至 `INFO` 日志；条件允许时对 `chunk_text` 字段采用应用层对称加密（AES-GCM）存储。

---

### 1.2 后台前端（`pnkx-ui`）依赖冗余与状态管理收敛

#### TD-04：统一 Markdown 渲染器并修复 XSS 隐患

**现状定位**
通过源码检索，`code/pnkx-ui/src` 中各编辑器与渲染库分布如下：
- `quill`：用于富文本 HTML 编辑组件 `src/components/Editor/index.vue`（及 `src/assets/js/quill-title.js`），服务于 `/note`、`/note-share` 等富文本场景。
- `cherry-markdown`：用于 Markdown 编辑组件 `src/components/CherryMarkdownEditor/index.vue`。
- `marked` + `dompurify`：用于 `src/components/ChatMessages.vue`、`src/mobile/views/search/index.vue`、`src/views/px/chat/custom/index.vue`。
- **安全隐患**：`src/mobile/views/note/obsidian-edit.vue`（第 92 行）和 `src/mobile/views/report/index.vue`（第 293 行）直接调用 `marked.parse(...)` 后渲染 HTML，**未经过 `DOMPurify.sanitize` 过滤**，存在存储型/反射型 XSS 风险。
- `x-markdown-vue`：仅在 `src/components/XMarkDown/index.vue` 中单独引入，与 `marked` 功能重叠。

**具体改造方案**
1. **立即修复 XSS 隐患（P0）**：
   - 抽离公共安全渲染工具 `src/utils/markdown.js`：
     ```js
     import { marked } from 'marked'
     import DOMPurify from 'dompurify'

     export function renderSafeMarkdown(content, options = { gfm: true, breaks: true }) {
       if (!content) return ''
       const rawHtml = marked.parse(String(content), options)
       return DOMPurify.sanitize(rawHtml)
     }
     ```
   - 将 `src/mobile/views/note/obsidian-edit.vue`、`src/mobile/views/report/index.vue`、`src/components/ChatMessages.vue`、`src/mobile/views/search/index.vue`、`src/views/px/chat/custom/index.vue` 全部统一替换为调用 `renderSafeMarkdown(...)`。
2. **下线冗余的 `x-markdown-vue`**：
   - 检查 `src/components/XMarkDown/index.vue` 的所有引用处，将其内部实现替换为 `renderSafeMarkdown`（配合 `highlight.js` 代码高亮样式）或直接复用 `ChatMessages` 的渲染逻辑；
   - 从 `code/pnkx-ui/package.json` 中移除 `x-markdown-vue` 并重新生成 `package-lock.json`。
3. **明确编辑器边界**：保留 `Editor/index.vue`（`quill`，仅用于 HTML 富文本笔记）与 `CherryMarkdownEditor/index.vue`（`cherry-markdown`，仅用于博客/Markdown 写作），禁止再引入第四套文本处理库。

**验收标准**
- `npm run verify`（含 `lint`、`build`、`check:mobile-map`、`validate:ui`）全部通过；
- 全项目无未经 `DOMPurify.sanitize` 包装的 `marked.parse` 调用；
- `x-markdown-vue` 从 `package.json` 彻底移除，构建产物 `dist/` 体积对比下降。

---

#### TD-05：`video.js` 升级与 `vuex` → `pinia` 迁移规划

**现状定位**
- `video.js` 当前为 `7.21.5`，仅在 `src/components/Video/index.vue` 中使用。
- 状态管理仍使用 `vuex: ^4.1.0`（位于 `src/store/`），而同仓库的 `pnkx-client` 已全面使用 `pinia`。
- UI 层同时依赖 `element-plus` 与 `vant`（支撑 `src/mobile/` 自适应路由）。

**具体改造方案**
1. **`video.js` 升级或轻量化**：
   - 若仅需播放 MP4/HLS 基础视频，评估升级 `video.js` 至 `^8.17.0`（注意检查 `@videojs-player/vue` 兼容性），或对常规 MP4 直接使用原生 `<video controls playsinline>` 替代，减少首屏/分包加载体积。
2. **`vuex` → `pinia` 渐进式迁移**：
   - 新增依赖 `pinia`（与 `pnkx-client` 保持同代），在 `src/main.js` 中注册 `createPinia()`，与现有 `vuex` store 短期共存。
   - 迁移顺序：新业务模块（如 AI 观测、工作台配置）强制使用 Pinia Store（`defineStore`） → 迁移 `tagsView`、`settings`、`permission` → 最后迁移 `user` 模块并卸载 `vuex`。
3. **PC/移动端组件边界**：新增页面严格遵守 `src/views/`（仅用 `element-plus`）与 `src/mobile/views/`（仅用 `vant`）物理隔离，禁止在 PC 页面混用 `vant` 组件。

---

### 1.3 前台（`pnkx-client`）与移动端（`pnkx-uniapp`）技术栈对齐

#### TD-06：`pnkx-client` Node 基线统一与 Nuxt 升级

**现状定位**
- `code/pnkx-client/.nvmrc` 为 `22.22.2`，`package.json` 的 `engines` 为 `^22.22.2 || ^24.15.0 || >=26.0.0`，但 `code/docs/DEPLOY.md` 仍写着“依赖 Node ≥ 20.12”。
- `nuxt` 版本为 `^3.2.2`（2023 年发布），`typescript` 为 `^4.9.5`。

**具体改造方案**
1. **统一环境文档与 CI**：将 `code/docs/DEPLOY.md` 中 `pnkx-client` 的 Node 要求更新为 `Node >= 22.22.2（与 .nvmrc 及 CI Node 22 对齐）`。
2. **Nuxt 3 小版本平滑升级（`3.2.2` → `3.13.x` 或 `3.14.x`）**：
   - 同步升级 `nuxt`、`@nuxt/devtools`（可选）及 `typescript`（`^5.4.0`），运行 `npx nuxi upgrade --force` 后锁定 `pnpm-lock.yaml`。
   - **重点回归验证点**：
     - `nuxt.config.ts` 中的模块兼容性（`@nuxtjs/tailwindcss`、`@nuxtjs/color-mode`、`@pinia/nuxt`、`@vueuse/nuxt`、`naive-ui` SSR 样式注入 `@css-render/vue3-ssr`）；
     - 博客首页、文章详情页（`markdown-it` + `tocbot`）、RSS/Sitemap 服务端路由及 Docker 镜像构建（`code/pnkx-client/Dockerfile`）。

---

#### TD-07：`pnkx-uniapp` 与 `pnkx-ui` 跨端 API 契约同步

**现状定位**
- `pnkx-uniapp` 基于 Vue 2 + uView UI，与 `pnkx-ui`（Vue 3）无法直接共享 Pinia/Composables 源码，但共用同一套 `pnkx-admin` 后端接口。

**具体改造方案**
1. **接口契约基线化**：依托 `pnkx-admin` 已集成的 `springdoc-openapi`（`2.6.0`），在开发环境开启 `SWAGGER_ENABLED=true` 导出 `/v3/api-docs` OpenAPI JSON 快照，存放于 `code/docs/api-contract/openapi.json`。
2. **契约校验脚本**：在 `pnkx-uniapp/tests/` 中扩展现有 `pnpm test:contracts` 测试，校验 `pnkx-uniapp/api/` 中核心接口（登录、记账、待办、药箱、AI 对话）的路径、HTTP 方法及关键请求字段是否与后端契约一致，避免后端改字段后移动端上线才报错。

---

### 1.4 后端（`pnkx-admin`）历史依赖清理

#### TD-08：移除 `commons-fileupload:1.5`

**现状定位**
- `code/pnkx-admin/pom.xml` 与 `code/pnkx-admin/pnkx-common/pom.xml` 引入了 `commons-fileupload:1.5`。
- 全仓库源码检索确认，仅 `code/pnkx-admin/pnkx-common/src/main/java/com/pnkx/common/exception/file/InvalidExtensionException.java` 直接继承了 `org.apache.commons.fileupload.FileUploadException`。

**具体改造方案**
1. 检查是否有控制器或全局异常处理器显式 `catch (FileUploadException e)`（`grep` 检索 `FileUploadException`）。
2. 修改 `InvalidExtensionException.java`：
   ```java
   // 移除 import org.apache.commons.fileupload.FileUploadException;
   // 改为继承标准 Exception 或项目自身的 FileException
   public class InvalidExtensionException extends Exception {
   ```
   （若 `GlobalExceptionHandler` 中有针对 `FileUploadException` 的处理，改为捕获 `InvalidExtensionException` 或 Spring 的 `MultipartException`。）
3. 从 `pnkx-common/pom.xml` 与根 `pnkx-admin/pom.xml`（`<dependencyManagement>` 及 `<commons.fileupload.version>`）中删除 `commons-fileupload` 坐标。
4. 运行 `mvn -B test` 与 `mvn -B package` 验证编译及测试通过。

---

#### TD-09：收敛 JSON 序列化规范（清除 `fastjson` 1.x 兼容包）

**现状定位**
- `pnkx-admin/pom.xml` 引入了 `com.alibaba:fastjson:2.0.53`（属于 fastjson 1.x API 兼容桥接包），在 `pnkx-framework`（`FastJson2JsonRedisSerializer`、`TokenService`、`LogAspect`、`AuthenticationEntryPointImpl`、`LogoutSuccessHandlerImpl`、`AbstractRepeatSubmitInterceptor`）、`pnkx-common`（`IpUtils`、`AddressUtils`）、`pnkx-ai`（`AiRunEvent`）及大量测试类中使用；而 `UniPushService` 已直接使用 `com.alibaba.fastjson2`。

**具体改造方案**
分三批渐进式替换，最终移除 `com.alibaba:fastjson` 依赖，统一为 **`fastjson2`（或 Spring 默认 Jackson）**：
1. **第一批（框架与工具层）**：
   - 将 `pnkx-common` 中 `IpUtils`、`AddressUtils` 的 `import com.alibaba.fastjson.*` 替换为 `com.alibaba.fastjson2.*`。
   - 将 `pnkx-framework` 中 `LogAspect`、`AuthenticationEntryPointImpl`、`LogoutSuccessHandlerImpl`、`AbstractRepeatSubmitInterceptor`、`SameUrlDataInterceptorAbstract` 替换为 `fastjson2`。
   - **重点注意 `TokenService.java` 与 `FastJson2JsonRedisSerializer.java`**：类名虽叫 `FastJson2JsonRedisSerializer`，内部却仍 import `com.alibaba.fastjson.JSON` 和 `ParserConfig`（1.x API）。迁移至 `fastjson2` 的 `JSON.toJSONBytes(t, JSONWriter.Feature.WriteClassName)` 与 `JSON.parseObject(..., JSONReader.Feature.SupportAutoType)` 时，**必须在测试环境验证 Redis 已有历史会话反序列化兼容性**（建议配合一次全站退出/清 Redis 缓存窗口发布）。
2. **第二批（AI 模块与业务模块）**：
   - 将 `pnkx-ai`（如 `AiRunEvent.java`）及 `pnkx-admin` 业务代码中的 `com.alibaba.fastjson.JSONObject` 批量替换为 `com.alibaba.fastjson2.JSONObject`。
3. **第三批（测试代码与依赖移除）**：
   - 替换 `src/test/java` 下的 `import com.alibaba.fastjson.*`，随后从 `pom.xml` 移除 `com.alibaba:fastjson`。

---

## 二、工程规范与工作区治理

### 2.1 GOV-01：清理根目录与历史残留文件

**现状盘点**
- 工作区根目录 `/Users/peihaoyu/PHY/pnkx` 存在：
  - `pnkx-pre-clean-backup.bundle`（约 21 MB Git bundle 备份）
  - `db-backups-20261027/`、`db-backups-20261209-agentscope/`
  - `pnkx_medicine_catalog_import.sql`（约 7.3 MB）、`diff_fire.sql`
  - `integration-logs/`、`prototypes/`
  - AI 工具状态目录：`.mimosa/`、`.v2c/`、`.video_agent/`、`.workbuddy-ai/`、`.zcode/`
- `code/` 目录下存在异常路径命名目录：`code/D:\phy\1.pnkx\file\uploadPath-backup`（Windows 路径字符串被当作 macOS 文件夹名创建），以及 `code/.mimosa/`、`code/.zcode/`、`code/pnkx-ui/src/.mimosa/`。

**执行步骤**
1. **确认 Git 跟踪状态**：确保上述目录均未被 Git 跟踪（`git status --ignored` 核实）。
2. **归档有效备份**：将 `pnkx-pre-clean-backup.bundle`、`db-backups-*` 与 `pnkx_medicine_catalog_import.sql` 移至工作区外的独立备份目录（如 `~/Backups/pnkx/` 或网盘/NAS），不要放在代码仓库同级或内部。
3. **删除残留目录**：
   - 确认 `code/D:\phy\1.pnkx\file\uploadPath-backup` 是否有有用素材后备份并删除该异常命名目录；
   - 清理确认不再使用的工具缓存目录（`.v2c`、`.video_agent`、`.workbuddy-ai`、`.zcode` 等），并在 `code/.gitignore` 中补充忽略规则（如 `.mimosa/`、`.workbuddy-ai/`、`D:\\*/`），防止再次被 IDE/CLI 工具误提交或索引。

---

### 2.2 GOV-02：全端版本号统一至 `3.4.0`

**现状定位**
- `code/README.md` 已标注为 `v3.4.0`；
- 以下文件仍停留在 `3.3.0`：
  1. `code/pnkx-admin/pom.xml`（`<version>3.3.0</version>` 与 `<pnkx.version>3.3.0</pnkx.version>`，以及所有子模块 `pom.xml` 的 `<parent><version>`）
  2. `code/pnkx-admin/pnkx-admin/src/main/resources/application.yml`（第 5 行 `pnkx.version: 3.3.0`）
  3. `code/pnkx-ui/package.json`（第 3 行 `"version": "3.3.0"`）

**具体改造方案**
1. 后端使用 Maven Versions 插件一键更新所有子模块 POM：
   ```bash
   cd code/pnkx-admin
   mvn versions:set -DnewVersion=3.4.0 -DgenerateBackupPoms=false
   ```
   并同步更新 `<pnkx.version>3.4.0</pnkx.version>` 与 `application.yml` 中的 `pnkx.version: 3.4.0`。
2. 前端更新 `code/pnkx-ui/package.json`（及 `package-lock.json`）中的 `"version": "3.4.0"`。
3. 后续在 `code/docs/DEPLOY.md` 中将版本号同步纳入发版 Checklist。

---

### 2.3 GOV-03：补齐 CI 质量门禁（`code/.github/workflows/ci.yml`）

**现状定位**
- `pnkx-client` Job 仅执行 `pnpm install` 与 `pnpm build`，未执行 `pnpm lint` 与 TypeScript 类型检查。
- `backend` Job 仅运行无外部依赖的单测，未在 CI 中实际验证 Flyway 全量迁移脚本（`V1.0.0` ~ `V1.9.27`）在真实 MySQL 8.x 中的可执行性。

**具体改造方案**

1. **增强 `pnkx-client` Job**：
   在 `pnpm build` 前增加静态检查步骤（建议先在本地运行一次修复存量报错，再开启 CI 强门禁）：
   ```yaml
      - name: 代码规范检查（ESLint）
        working-directory: pnkx-client
        run: pnpm lint

      - name: TypeScript 类型检查
        working-directory: pnkx-client
        run: pnpm exec nuxi typecheck
   ```

2. **新增 `flyway-verify` Job（MySQL 服务容器验证迁移脚本）**：
   在 `ci.yml` 中增加轻量级 MySQL 8.0 service job，专门验证所有 Flyway SQL 脚本能从零库顺序执行到底，彻底杜绝“SQL 语法错误或版本冲突号上线才发现”的问题：
   ```yaml
  flyway-verify:
    name: Flyway 数据库迁移全量校验
    runs-on: ubuntu-latest
    services:
      mysql:
        image: mysql:8.0
        env:
          MYSQL_ROOT_PASSWORD: root
          MYSQL_DATABASE: pnkx_ci
        ports:
          - 3306:3306
        options: >-
          --health-cmd="mysqladmin ping -h localhost -proot"
          --health-interval=10s
          --health-timeout=5s
          --health-retries=5
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: '21'
          cache: maven
      - name: 执行 Flyway Migrate（从空库到最新版本）
        working-directory: pnkx-admin
        run: |
          mvn -B -pl pnkx-admin flyway:migrate \
            -Dflyway.url="jdbc:mysql://127.0.0.1:3306/pnkx_ci?useUnicode=true&characterEncoding=utf8&useSSL=false&serverTimezone=GMT%2B8" \
            -Dflyway.user=root \
            -Dflyway.password=root \
            -Dflyway.locations=filesystem:pnkx-admin/src/main/resources/db/migration
   ```
   > 注：需在 `pnkx-admin/pnkx-admin/pom.xml` 中配置 `org.flywaydb:flyway-maven-plugin`（版本与 Spring Boot 3.3.5 管理的 Flyway 版本一致）并引入 `flyway-mysql`。

---

## 三、分批次实施建议与验证命令

### Batch 1（P0 · 安全与基础治理，建议优先合并）
- **包含任务**：`TD-04`（XSS 修复 + 移除 `x-markdown-vue`）、`GOV-01`（工作区清理）、`GOV-02`（版本统一 `3.4.0`）、`TD-01`（`ChatProfile` + `TEXT_DELTA` 收口）。
- **本地验证命令**：
  ```bash
  # 后端编译与全量单测
  cd code/pnkx-admin && mvn -B test

  # 后台前端完整门禁（Lint + Build + 路由一致性 + UI 规范 + 单元/E2E）
  cd code/pnkx-ui && npm run verify && npm run test:unit
  ```

### Batch 2（P1 · 闭环、升级与 CI 门禁）
- **包含任务**：`TD-02`（Embedding 探针与 AI 观测看板）、`TD-06`（`pnkx-client` Nuxt 升级）、`TD-08`（移除 `commons-fileupload`）、`GOV-03`（CI 补齐 `lint` / `typecheck` / `flyway-verify`）。
- **本地验证命令**：
  ```bash
  # 前台构建与类型检查
  cd code/pnkx-client && pnpm lint && pnpm exec nuxi typecheck && pnpm build
  ```

### Batch 3（P2 · 长期技术债演进）
- **包含任务**：`TD-03`（敏感域索引隔离设计）、`TD-05`（`video.js` / `pinia` 渐进迁移）、`TD-07`（跨端接口契约自动化）、`TD-09`（`fastjson` 1.x 全量收敛）。
