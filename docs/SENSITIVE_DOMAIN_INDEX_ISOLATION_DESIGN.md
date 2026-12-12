# 敏感域（日记 / 药箱）知识索引隔离设计

日期：2026-12-12。状态：**仅设计，不实施**（对应技术债方案 TD-03 的「实施前必须满足」规范；日记与药箱内容当前不在知识索引内，本设计是未来任何入索引动作的前置条件）。

## 1. 背景与红线

- `AGENTSCOPE_NEXT_PHASE_PLAN.md` 将日记、药箱列入知识索引「不做清单」：健康与情绪数据高度敏感，且属于单用户隐私。
- 现状核对（2026-12-12）：知识索引来源注册表 `KnowledgeSourceAdapters.SUPPORTED = {blog, note, book_excerpt, custom_reply, web_article}`，无 diary / medicine；`px_ai_knowledge_document` 无敏感域内容。
- **红线**：未取得本设计全部验收项之前，禁止把 diary / medicine 注册为知识来源；禁止在工具、检索、向量、导出任何路径透出日记或药箱原文。

## 2. 威胁模型

| # | 威胁 | 现有防线 | 本设计补强 |
| --- | --- | --- | --- |
| T1 | A 用户的敏感内容被 B 用户检索到 | scope=public/user + owner 过滤在最内层 SQL | 敏感域行必须 owner 匹配且双开关打开（§4），默认 SQL 显式排除 |
| T2 | 模型把敏感原文写入回复 / 摘要 / 日志 | 引用即时重验、INFO 不打正文 | 敏感域块禁止进入通用答案缓存与 INFO 日志（§6） |
| T3 | 运维 / 备份路径泄露（向量表直读、DB 备份、日志） | 备份目录用户可读 | 应用层加密（§6.2）+ 备份保留现状，不入仓 |
| T4 | 渠道助手 / 报告等旁路检索绕过知识库门控 | ChannelAssistantService 复用同一检索服务 | 过滤逻辑下沉到检索 SQL 与向量 SQL 本身（§5），任何调用方无法绕过 |
| T5 | 用户误开开关后全量可搜 | 无 | 开关按域独立、需显式 confirm，默认 90 天过期需重新确认（§4） |

## 3. 表结构设计

`px_ai_knowledge_document` 增加两列（草案，实施时走独立 Flyway 迁移）：

```sql
-- V1.9.xx__ai_knowledge_sensitive_domain.sql（示例编号，实施时取下一个可用版本）
ALTER TABLE px_ai_knowledge_document
    ADD COLUMN sensitive_domain VARCHAR(32) NULL AFTER scope,
    ADD COLUMN sensitive_since DATETIME(3) NULL AFTER sensitive_domain;
CREATE INDEX ix_ai_knowledge_doc_sensitive (sensitive_domain, owner_id, index_state);
```

- `sensitive_domain`：NULL 表示非敏感域（现有全部行保持 NULL，语义零变化）；值域初始 `{diary, medicine}`。
- 同步约束：`px_ai_knowledge_chunk` 不加列——敏感域以文档为单位声明，chunk 通过 doc_id 归属，避免两表状态不一致。
- 向量表 `px_ai_knowledge_vector` 不加列：向量随 chunk/doc 归属，检索时按 doc_id JOIN document 过滤。

**默认检索 SQL 显式排除**（§5 的所有入口统一收口在一个 WHERE 片段）：

```sql
and (d.sensitive_domain is null or (d.sensitive_domain is not null and d.owner_id = ? and :sensitive_allowed))
```

`outbox` 侧同规则：敏感域来源的 reindex 事件只在开关打开时才被消费建索引；关闭开关时先删除该域该用户的 doc/chunk/vector 三表数据再停索引（可回滚：关闭不删数据，只停消费——见 §8）。

## 4. 显式授权开关

复用 `px_ai_user_preference`（namespace `knowledge`，需扩 `UserAiPreferenceService.ALLOWED_KEYS`）：

| pref_key | 默认 | 语义 |
| --- | --- | --- |
| `knowledge.sensitive.diary.enabled` | `false` | 允许把本人日记入索引并参与本人检索 |
| `knowledge.sensitive.medicine.enabled` | `false` | 同上，药箱 |

约束：

1. **双开关语义**：偏好开关（本人意愿）+ 运行层能力开关（`AiCapabilitiesService` 新增 `sensitiveDomainEnabled`，部署级总闸，默认 false）。两者同时为 true 才生效。
2. `source` 记录 `manual`，写入必须走既有 `confirm()` 流程（用户在 AI 偏好页显式确认，产生 `confirmed_at`），`expires_at` 设 90 天，过期自动失效回到关闭态——用户每年至少重新确认一次。
3. 执行主体检查：只有 `AiExecutionPrincipal` 为 `LOGIN_USER` 且 owner 匹配的请求才可能命中敏感域行；`GUEST` / `SCHEDULED_TASK` / `CHANNEL_SUBJECT` 永远不可见（在 SQL 参数层保证，见 §5）。
4. 偏好值只进服务端判断，不进入任何 prompt 注入（`injection_enabled=0` 的键不适用本节，二者互不影响）。

## 5. 检索路径收口

所有调用方统一经由 `KnowledgeRetrievalService.search(ownerId, query, sourceTypes)` 与 `KnowledgeVectorService.search(...)`：

1. **LIKE 路径**（RetrievalService.search）：WHERE 增加 §3 的过滤片段；调用方新增参数 `boolean sensitiveAllowed`（由偏好+能力开关与 owner 匹配推导），**不**从请求/模型参数透传。
2. **向量路径**（VectorService.search）：按 `doc_id` JOIN document 加同一过滤；余弦召回在过滤后的候选集内计算。
3. **RRF 融合**（fuse）：不改变排序逻辑，敏感域与普通块同池排序——开关打开时用户对自己的敏感内容不应被降权。
4. **ChannelAssistantService / KnowledgeProfile / 报告**：不直接写 SQL，一律走上述服务；`sensitiveAllowed` 由服务内部按 owner + 双开关推导，调用方无参数可传（T4 防线）。
5. 引用（citation）路径不变：`KnowledgeCitationService.expand` 已做实时重验，需追加同一 sensitive 过滤，防止拿到 citationId 后绕过搜索过滤。

## 6. 落盘与日志脱敏

### 6.1 日志红线

- `INFO/WARN` 级别禁止输出敏感域 chunk 文本、标题、heading_path；需要排障时输出 `doc_id + source_type + sensitive_domain` 元数据。
- `KnowledgeOutboxService` / `KnowledgeVectorService` 现有日志已遵循「不打正文」，敏感域来源接入时在 DEBUG 级也只打元数据。
- 模型响应缓存：敏感域来源参与的请求不写通用答案缓存（缓存指纹键已含消息角色，追加「命中敏感域」标记位直接跳过写缓存）。

### 6.2 可选：应用层加密（AES-GCM）

- 若实施：仅加密 `px_ai_knowledge_chunk.text` 与 `px_ai_knowledge_vector.embedding` 之外的正文列 `px_ai_knowledge_document.title` 不加密（检索需 LIKE 匹配，见权衡）。
- 权衡：LIKE 检索依赖明文；加密后 LIKE 路径对该域退化为「仅向量 + 标题哈希匹配」。因此加密方案为**第二阶段**，与向量可用性强绑定：向量不可用时敏感域直接不参与检索（fail-closed）。
- 密钥：不入库、不入仓，从部署环境变量注入（如 `AI_SENSITIVE_DOMAIN_KEY`），轮换 = 重新索引该域。
- 数据库备份仍是密文，DBA / 备份泄露面收窄；向量表为浮点向量，泄露风险见 §2 T3 备注（向量可被近邻反推，属残余风险，记录不消除）。

## 7. 验收清单（实施前必须全部可自动验证）

1. **默认不可见**：新环境零配置时，向 `px_ai_knowledge_document` 手工插入 `sensitive_domain='diary'` 行，任何检索路径（LIKE / 向量 / citation / 渠道助手）结果中不出现该行——集成测试断言。
2. **开关关闭不可见**：插入数据 + 偏好为 false → 无结果。
3. **仅本人可见**：用户 A 开开关，B 检索 A 的敏感域内容 → 无结果；A 检索 → 有结果。
4. **能力总闸**：偏好开 + `sensitiveDomainEnabled=false` → 无结果。
5. **过期重确认**：`expires_at` 过期后 → 无结果。
6. **日志红线**：敏感域检索的日志输出不含 chunk 文本（测试捕获 appender 断言）。
7. **fail-closed**：向量不可用时敏感域来源不参与混合检索。
8. **迁移幂等**：加列迁移可重复执行；回滚 = `ALTER TABLE ... DROP COLUMN`（数据即索引产物，可重建）。

## 8. 回滚与不做清单

- 关闭顺序：能力总闸 → 用户偏好 → 删除该域 doc/chunk/vector 三表该用户数据。偏好关闭**不删数据**（用户重新打开即可恢复），能力总闸关闭不影响已建索引但全部不可见。
- 依旧不做：日记 / 药箱内容进入跨用户检索、进入报告生成、进入渠道助手广播、进入模型微调或外部服务；敏感域向量不做跨用户共享索引。
- 若未来引入更多敏感域（如财务明细），必须：新域进 `sensitive_domain` 值域 + 新偏好键 + 本清单验收重跑。

## 9. 实施前置条件

- 产品层面明确「用户主动开启」入口文案与风险提示（AI 偏好页）。
- 本设计评审通过后，按 §3 迁移 → §4 开关 → §5 检索 → §6 脱敏顺序实施，每步独立可回滚。
- 实施前重跑知识库既有回归（召回评估、coverage、渠道助手契约）确认零行为变化（`sensitive_domain IS NULL` 现状下过滤恒真）。
