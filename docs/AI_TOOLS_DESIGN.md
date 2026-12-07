# AI 助手工具目录未实现工具设计方案（M3/M4）

2026-12-06 更新。下文保留开发前规格。仓库提交 `b6a82b9` 已接入文中 8 个工具的意图处理器及相关迁移，后续优先验证跨端搜索、确认与恢复。下一轮排期见 [生态完善需求](FUNCTION_DESIGN_OPTIMIZATION.md#16-生态完善需求2026-12-06)。

> 对应目录定义：`pnkx-ui/src/utils/aiToolCatalog.js`（plannedTools）、后端注册表 `pnkx-admin/pnkx-admin/src/main/java/com/pnkx/web/service/intent/AiToolRegistry.java`
> 页面模板参照：[MEDICINE_CABINET_DESIGN.md](MEDICINE_CABINET_DESIGN.md)
> 约定基线：Flyway 当前最高 **V1.9.8**，本次新增迁移从 **V1.9.9** 起连续分配（按落地顺序可微调，文中版本号为建议值）；表名 `px_` 前缀、`ENGINE=InnoDB utf8mb4 utf8mb4_bin`；意图 handler 落位 `pnkx-admin/pnkx-admin/src/main/java/com/pnkx/web/service/intent/`；操作计划执行工具落位 `pnkx-admin/pnkx-admin/src/main/java/com/pnkx/web/service/operation/`。

## 1. 现状盘点

### 1.1 目录与实现状态

工具目录由两层组成：前端清单（`aiToolCatalog.js`，注册状态以服务端 `GET /ai/tools` 为准）+ 后端 Spring 注册表（`AiToolRegistry` 收集全部 `IntentHandler`）。当前 **19 个已注册工具均有真实执行代码**；规划清单 10 项中 `assignment`、`calendar_query` 已实现并注册（运行时自动从 planned 过滤），**真正未实现的是以下 8 个**（全仓无 handler、无表、无页面）：

| 工具 ID | 标题 | 分类 | 阶段 | 落地策略 |
| --- | --- | --- | --- | --- |
| budget_manage | 预算管理 | 财务 | M3 | 纯 AI 层接入，领域零新增 |
| bookkeeping_manage | 账单管理 | 财务 | M3 | AI 层接入 + 通用查重新做 |
| reminder_manage | 周期提醒 | 日程 | M3 | 扩展提醒引擎 + AI 层接入 |
| web_to_content | 网页转内容 | 内容 | M4 | AI 层接入 + 新执行工具 |
| reading_manage | 阅读管理 | 内容 | M4 | 新增摘录域 + AI 层接入 |
| family_inventory | 家庭库存 | 饮食与采购 | M4 | 全新领域（同构药箱）+ AI 层接入 |
| gift_plan | 礼物准备 | 生活 | M4 | 轻量礼物想法表 + AI 层接入 |
| life_search | 统一搜索 | 通用 | M4 | 抽 service 共用，领域近零新增 |

### 1.2 机制链摘要（新工具共用）

`POST /ai/chat/stream`（AiController L114）→ 意图识别（LLM 枚举全部 handler 的 `promptDescription` + `KEYWORDS` 关键词兜底）→ 只读工具流式回答；写库工具产出规范化草稿 → `LocalIntentPlanService.prepare` 生成 `px_operation_plan(+px_operation_step)` 预览（15 分钟有效）→ 草稿存 Redis `AI_PENDING_ACTION:{userId}`（600s TTL，每用户仅一条）→ SSE 推 `event: operation-plan` + `[PENDING_CONFIRM]` → 前端 ChatPlanCard 渲染确认卡 → `POST /ai/pending/confirm` → `OperationPlanService.execute` 以 run_token 租约逐步骤独立事务执行 → 审计进 `px_ai_operation_log`；支持重试/撤销（compensate）。

已注册 toolCode 全集（`OperationPlanService` L174-251 分派）：`assignment.transfer`、`shopping.manage`、`shopping.add`、`bookkeeping.create`、`content.publish`、`todo.create/update/complete/delete`、`note.create`、`diary.create`、`commemoration.create`、`recipe.create`、`meal.create`、`shopping.generate`。本文新增 17 个 toolCode，由 7 个执行工具类承载（BudgetMutationTool、BookkeepingMutationTool、ReminderMutationTool、WebToContentTool、BookMutationTool、InventoryMutationTool、GiftIdeaMutationTool）：`budget.set/delete`、`bookkeeping.update/delete`、`reminder.create/toggle/delete`、`web_to_content.convert`、`book.create/update/progress/excerpt.create`、`inventory.add/use/adjust`、`gift.idea.create/status`。

## 2. 新工具接入规范（每工具必做的登记清单）

1. **Handler**：`intent/` 下新增类实现 `IntentHandler`（只读）或 `ConfirmableIntentHandler`（写库），加 `@Component` 即被 `AiToolRegistry` 自动收集；`promptDescription()` 需声明 `slots: {...}` 并写清与相邻意图的划界（参照 `IntentDetectionService.buildPrompt` L55-56 的约束行写法）。
2. **toolCode 注册**：写库工具的新 toolCode 在 `OperationPlanService.validate/run` 分派处注册（L174-251、L421-433），步骤数上限 20、单输入 ≤2000 字符沿用现有校验；草稿字段规范收敛放在 Tool 的 `prepare()`。
3. **前端计划卡**：`pnkx-ui/src/utils/operationPlanPresentation.js` 的 `toolLabels` 与 `planFields` 补新 toolCode 中文标签与展示字段（注意：现有 `assignment.transfer`、`shopping.manage` 缺标签，本次顺手补上）。
4. **关键词兜底**：`IntentDetectionService.KEYWORDS`（L19-34）加新意图条目——LLM 不可用或返回 chat 时，未登记的新意图永远兜底为 chat。
5. **写库名单**：写库意图同步登记 `IntentDetectionResult.isWriteIntent`（L35-42）与 `PxAiOperationLogServiceImpl.isWriteIntent`（L134-149）两处，否则置信度阈值（0.72/0.60）与 isWrite 审计不生效。
6. **目录元数据**：`aiToolCatalog.js` 将对应行从 `plannedTools` 移入 `rows`（补示例问法）；服务端注册后目录状态自动从"规划中"翻为"已注册"。
7. **测试**：Tool 的 `validate/run` 后端单测；涉及新页面时补 `pnkx-ui/tests/unit/route-map.test.mjs` 断言与 `tests/e2e/07-ai.spec.mjs` 意图 case（mock SSE，`tests/mock-server/`）；纯前端逻辑改动用 node 提取源码跑断言验证即可。

## 3. budget_manage 预算管理（M3）

### 3.1 现状与可复用点

- 实体 `PxBookkeepingBudget`（表 `px_bookkeeping_budget`，`month CHAR(7)` + `typeId`（0=月度总预算，否则二级分类），唯一键 `(month, type_id, create_by)`，V1.4.7）。
- 服务 `IPxBookkeepingBudgetService`：`listBudgets(month)` / `getBudgetStatus(month)`（实时算 used/remaining/percent/exceeded）/ `saveBudget`（同月同分类 upsert）/ `deleteBudget(id)`。
- Controller `PxBookkeepingBudgetController`（`/bookkeeping/budget/*`）；PC 页面 `views/px/life/bookkeeping/BudgetPanel.vue`、移动端 `mobile/views/bookkeeping/budget.vue` 均已存在，**无需新页面**。
- 权限为编程式（读 `getVisibleUserIds("budget")`、写 `canWrite(ownerId,"budget")`），服务层已有，AI 执行工具复用即可。

### 3.2 AI 层设计

- `BudgetManageHandler implements ConfirmableIntentHandler`：

  ```
  promptDescription: 用户想设置、查询或删除预算。设置/删除需确认后执行；查询剩余额度只读。
  slots: {"action":"set/query/delete","month":"yyyy-MM","categoryId":0,"amount":2000}
  约束：categoryId 为 0 表示月度总预算；账单分析用 analysis，记一笔账用 bookkeeping。
  ```

  - `query`：调 `getBudgetStatus(month)`（month 缺省当月），流式输出预算表+剩余额度+超支提示。
  - `set`：草稿 `{"month","typeId","amount","typeName","operationPlanId"}`；categoryId 缺失时先列出本人分类请用户补选，不猜。
  - `delete`：草稿 `{"month","typeId","budgetId","typeName"}`；budgetId 由查询定位，validate 时复核存在性与归属。
- 新执行工具 `operation/BudgetMutationTool`（supports `budget.set` / `budget.delete`）：

  - validate：month 匹配 `yyyy-MM`；amount>0 且 ≤2 位小数；typeId=0 或归属本人的支出二级分类（`px_bookkeeping_classification` for update）；delete 时预算行存在且 `canWrite(ownerId,"budget")`。
  - run：set → `saveBudget`（upsert 语义现成，结果 `{sourceType:"budget", sourceId, month, typeId}`）；delete → `deleteBudget`。两者均可撤销（撤销即删行/恢复原金额，快照存 result_json）。

### 3.3 登记与测试

按第 2 章清单：KEYWORDS 加「预算/额度/超支」；isWriteIntent 两处名单加 `budget_manage`；目录行移入 rows（示例"这个月餐饮预算还剩多少""把下月总预算设为5000"）；`budget.set/budget.delete` 补标签；Tool 单测覆盖 upsert 与越权删除拒绝。

### 3.4 工作量

handler 0.5 + tool 0.5 + 登记与单测 0.5 + 联调 0.5 ≈ **2 人日**。

## 4. bookkeeping_manage 账单管理（M3）

### 4.1 现状与可复用点

- `PxBookkeepingRecord`（表 `px_bookkeeping_record`）：type 分类 id、payTime、money DECIMAL(18,2)、account、remark（≤255）、images、delFlag、clientUuid。
- 修改/删除已有 HTTP 入口（`PUT /bookkeeping/record`、`DELETE /bookkeeping/record/{ids}`），Service 侧 `updatePxBookkeepingRecord` / `deletePxBookkeepingRecordByIds` 均先 `requirePrivateOwner`（仅本人可写，群组不可写）——AI 工具沿用该语义。
- **通用查重不存在**：只有微信导入预览里有"同日同金额或同单号"判定（`PxBookkeepingRecordController.importWechat` L68、标记 L75）。本次将其泛化为 Service 方法。

### 4.2 数据库变更

无新表。仅把查重规则抽为 `IPxBookkeepingRecordService.findDuplicateRecords(PxBookkeepingRecord cond)`：规则=同一创建人内「同日 + 同金额（±0.01）」或「remark 含相同交易单号」，按组返回成对/成簇记录；微信导入改为复用该方法（行为等价，回归点在导入预览勾选状态）。

### 4.3 AI 层设计

- `BookkeepingManageHandler implements ConfirmableIntentHandler`：

  ```
  promptDescription: 用户想修改或删除已有账单，或检查疑似重复账单。修改/删除需确认。
  slots: {"action":"update/duplicates/delete","recordId":1,"money":28.5,"payTime":"yyyy-MM-dd HH:mm:ss","category":"餐饮","remark":"备注","month":"yyyy-MM"}
  约束：新增记账用 bookkeeping，本工具只改/删/查重；查重只读，删除建议以查重结果为依据。
  ```

  - `duplicates`：可带 month/keyword 过滤，输出疑似重复分组列表（id/时间/金额/分类/备注/命中原因），提示"确认后可让我删除其中多余的一条"。
  - `update`：草稿带 `recordId` + 变更字段快照（旧值→新值）；money/type/payTime/remark/account 白名单，字段缺失时先展示当前值请用户确认改什么。
  - `delete`：草稿带 `recordId`（逻辑删除）。
- 新执行工具 `operation/BookkeepingMutationTool`（supports `bookkeeping.update` / `bookkeeping.delete`）：

  - validate：record 存在且 `requirePrivateOwner` 同语义（本人）；update 时字段白名单与格式校验（money>0 两位小数、payTime 不晚于当前+1min、remark≤255、分类/账户归属本人 for update）；执行时带锁复核 record 未被并发改动。
  - run：update → `updatePxBookkeepingRecord`；delete → `deletePxBookkeepingRecordById`。删除可撤销（快照整行，撤销重插）；修改可撤销（恢复旧值快照）。

### 4.4 登记与测试

KEYWORDS 加「改账/删掉那笔账/重复账单」；isWriteIntent 加 `bookkeeping_manage`；目录行移入 rows（示例"查一下上周有没有重复记账""把昨天那笔28块的餐饮改成35"）；`bookkeeping.update/delete` 补标签；单测覆盖查重规则（同日同金额、单号、边界 ±0.01）与越权拒绝。

### 4.5 工作量

查重泛化 1 + tool 0.75 + handler 0.5 + 登记单测 0.5 ≈ **2.5 人日**。

## 5. reminder_manage 周期提醒（M3）

### 5.1 现状与可复用点

- 统一提醒引擎：`px_life_reminder`（`remind_time` 绝对时刻 + `stage`（custom/start/due/overdue:N，V1.9.5）+ `last_triggered_time` 防重发 + `enabled`），quartz `LifeReminderTask.dispatch` 每分钟扫描投递（websocket → uniPush → 邮件，渠道开关 `sys.life.remind.channel.*` + 用户偏好 `px_reminder_preference`）。
- **无周期重复能力**：表无 repeat 字段；`bindReminder` 白名单 sourceType ∈ {todo, commemoration, menstruation}（`PxLifeReminderServiceImpl.validateReminderSource` L146-171）。
- 页面已存在：PC `views/px/life/reminder/index.vue`、移动端 `mobile/views/reminder/{index,settings}.vue`，仅需小改。
- 近似先例：待办多阶段节点由 `syncTodoStages`（L326-344）按计划时间展开多个一次性时刻——周期滚动生成沿用该思路。

### 5.2 数据库变更（V1.9.9__reminder_repeat.sql）

```sql
ALTER TABLE px_life_reminder
  ADD COLUMN repeat_type varchar(10) NOT NULL DEFAULT 'none' COMMENT 'none/daily/weekly/monthly',
  ADD COLUMN repeat_interval int NOT NULL DEFAULT 1 COMMENT '间隔数：daily 每N天',
  ADD COLUMN repeat_days varchar(20) DEFAULT NULL COMMENT 'weekly:1-7逗号分隔; monthly:日号';
```

行为差异说明：存量行 `repeat_type='none'`，dispatch 触发逻辑对 none 行为完全不变（仅新增 else 分支），零回归风险。

### 5.3 后端设计

- 引擎滚动：`dispatchReminders` 中某行触发成功且 `repeat_type != 'none'` 时，同一事务内计算下一次 `remind_time`（daily：+interval 天；weekly：repeat_days 中下一个匹配 weekday；monthly：下月该日号，clamp 月末）并回写 `remind_time`、`last_triggered_time=now`、`stage='custom'` 复位。`last_triggered_time` 防重发语义不变。
- 自定义周期提醒的 sourceType 约定为 `custom`：`validateReminderSource` 白名单增加 `custom`（无来源实体，仅校验 userId=本人）。
- `ReminderManageHandler implements ConfirmableIntentHandler`：

  ```
  promptDescription: 用户想创建周期提醒（每天/每周/每月），或暂停、恢复、删除、查看自定义提醒。
  slots: {"action":"create/pause/resume/list/delete","title":"事项","repeatType":"daily/weekly/monthly","repeatDays":"1,3,5 或 日号","remindTime":"HH:mm 或完整时间","leadMinutes":30}
  约束：待办/纪念日的节点提醒仍由各自工具管理，本工具只管独立的自定义提醒。
  ```

  - `create`：草稿 `{"title","remindTime"(首个触发时刻，AI 从 HH:mm 推下一次), "repeatType","repeatInterval","repeatDays","operationPlanId"}`；无周期词且无明确时间时反问。
  - `pause/resume/delete`：按 id 或标题查询定位（多个同名时列出让用户选编号），草稿带 reminderId + 动作。
- 新执行工具 `operation/ReminderMutationTool`（supports `reminder.create` / `reminder.toggle` / `reminder.delete`）：validate 校验 title≤100、remindTime 未来、repeatType 枚举、weekly/monthly 必须给 repeat_days、id 归属本人；run 写行/切 enabled/逻辑删除，均走统一引擎行，投递零改动。

### 5.4 前端与登记

- PC/移动提醒中心页面加「周期」列与编辑字段（repeatType 选项 + repeatDays 输入），纯小改。
- KEYWORDS 加「每天提醒/每周提醒/周期提醒」；isWriteIntent 加 `reminder_manage`；`reminder.create/toggle/delete` 补标签；目录行移入 rows；单测覆盖滚动计算（月末 clamp、weekday 匹配）与 none 行为不变。

### 5.5 工作量

迁移 0.25 + 引擎滚动 1 + 白名单 0.25 + tool+handler 1 + 页面 0.5 + 单测联调 0.5 ≈ **3 人日**。

## 6. web_to_content 网页转内容（M4）

### 6.1 现状与可复用点

- `PxWebArticle`（表 `px_web_article`）：`fetch_status`（0/1/2）与 `ai_status` 独立双状态，`content_text` 为清洗后正文，按 create_by 隔离；抓取/AI 摘要由 `PxWebArticleTaskService` 异步两级线程池完成。
- 转换机制可复用：`ContentPublishHandler.privacyRisks/redact`（同包 static，L117-135）、`generateDraft` 的 JSON 产出模式（L101-115）；入库管道 `LocalCreateTools.run` 已支持 `note.create/recipe.create`（校验与撤销齐备）。
- `RecipeHandler` 已有"网页→菜谱 JSON"的成熟 prompt（L33-40）与 `RecipePageReader` 抓取。

### 6.2 AI 层设计

- `WebToContentHandler implements ConfirmableIntentHandler`：

  ```
  promptDescription: 把已收藏的网页整理成笔记、菜谱或书单条目。需先剪藏（web_clip），转换需确认后入库。
  slots: {"action":"to_note/to_recipe/to_reading","articleId":1,"url":"可选"}
  约束：直接收藏网页用 web_clip；转博客草稿用 content_publish；本工具要求网页已剪藏成功。
  ```

  - 来源解析：articleId 优先；给 url 则按 urlHash 查本人剪藏记录；无匹配或 `fetch_status != 1` 时提示"该网页还没剪藏或正文还没抓完，先用『收藏网页』收藏，稍后再转"。**不现场抓取**（边界）。
  - 转换：`redact` 后取 `content_text`（>6000 字截断并注明"长文已截断"，沿用 ContentPublishHandler 阈值）→ AI 按目标输出 JSON：
    - to_note：`{"title","content"(HTML 段落),"tags"}`；
    - to_recipe：复用 RecipeHandler 结构 `{"title","servings","ingredients":[{name,quantity}],"notes"}`，url 随草稿带上；
    - to_reading：`{"title","author","description"}`（书单条目，status='shelved'）。
- 新执行工具 `operation/WebToContentTool`（单步 toolCode `web_to_content.convert`）：

  - prepare：收敛 `{"action","articleId","articleUrlHash","sourceHash"(正文 SHA-256),"payload"{...}}`。
  - validate：article 存在/归属本人/fetch_status=1；`sourceHash` 与当前 `content_text` 复核（重抓导致正文变化则拒绝并提示重新发起）；payload 长度限制同 LocalCreateTools（title≤100、content≤20000、食材 1-100 条等）。
  - run：按 action 写 `PxNote` / `PxRecipe+PxRecipeIngredient` / `PxBook(status='shelved')`，结果 `{"sourceType":"web_to_content","targetType","targetId"}`；可撤销（删除新建目标，引用检查同 LocalCreateTools）。

### 6.3 登记与测试

KEYWORDS 加「整理网页/网页转笔记」；isWriteIntent 加 `web_to_content`；`web_to_content.convert` 补标签；目录行移入 rows（示例"把昨天收藏的那篇下厨房菜谱转成菜谱库条目"）；单测覆盖 fingerprint 复核与三类目标写入。

### 6.4 工作量

tool 1 + handler 与三目标 prompt 0.75 + 登记单测 0.5 ≈ **2 人日**。

## 7. reading_manage 阅读管理（M4）

### 7.1 现状与可复用点

- `PxBook`（表 `px_book`）：status（reading/finished/shelved）、进度（last_read_chapter_id/name/time）、target_finish_date、章节数——书单/进度/目标全现成。
- **摘录完全没有**：无实体/表/页面（全仓确认）。
- 书城页面已存在：PC `views/px/app/book/{index,chapter,reader}.vue`、移动端 `mobile/views/book/{index,detail,edit,reader}.vue`、API `api/px/app/book.js`。
- 阅读域为纯个人数据（Controller 注入 createBy，无 @DataScopeSelf），摘录沿用。

### 7.2 数据库变更（V1.9.10__book_excerpt.sql）

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| id | BIGINT PK AUTO_INCREMENT | |
| book_id | BIGINT NOT NULL | 所属书，索引 idx_book_id |
| content | varchar(2000) NOT NULL | 摘录正文 |
| chapter_ref | varchar(100) | 章节/页码引用，可空 |
| note | varchar(500) | 个人感想，可空 |
| del_flag / create_by / create_time / update_by / update_time | | 常规 |

### 7.3 后端设计

- `PxBookExcerpt` po + mapper + `IPxBookExcerptService`（list by bookId / add / update / delete，本人校验同 PxBook）+ `PxBookExcerptController`（`/myBook/excerpt`：GET list?bookId=、POST、PUT、DELETE /{ids}）。
- `ReadingManageHandler implements ConfirmableIntentHandler`：

  ```
  promptDescription: 管理书单与摘录：添加书、改阅读状态、记录进度、新增摘录、查询书单或摘录。写入需确认。
  slots: {"action":"add_book/update_status/update_progress/add_excerpt/query/list_excerpts","bookId":1,"title":"书名","author":"作者","status":"reading/finished/shelved","chapter":"章节名或序号","content":"摘录内容","keyword":"搜索词"}
  约束：把网页转成书单条目用 web_to_content；读书笔记转博客用 content_publish 的 book_to_note。
  ```

  - `query`：按 status/keyword 列书单（含进度百分比=chapter_no vs last_read_chapter_id 推算）。
  - `update_progress`：按章节名/序号在章节列表中 AI 匹配 chapterId，匹配多个时列出让用户选；草稿带 bookId+chapterId。
  - 写操作草稿与 toolCode：add_book → `book.create`；update_status → `book.update`；update_progress → `book.progress`；add_excerpt → `book.excerpt.create`。新执行工具 `operation/BookMutationTool`（supports 四个 code，TodoMutationTool 多 code 模式）：validate 校验书归属本人、status 枚举、chapterId 属于该书、excerpt content≤2000；run 调 `IPxBookService.insertBook/updateBook`（status/目标日字段）、`PUT /progress` 同语义的 `updateReadingProgress`、`IPxBookExcerptService.add`。全部可撤销（删行/恢复旧值）。

### 7.4 前端与登记

- PC `views/px/app/book/index.vue` 行操作加「摘录」弹窗（列表+新增，FlowList 风格）；移动端 `mobile/views/book/detail.vue` 加摘录区。无新路由（复用书城页面），无需改 router map。
- KEYWORDS 加「书单/摘录/读书进度」；isWriteIntent 加 `reading_manage`；四个 book.* code 补标签；目录行移入 rows（示例"加一本书：《三体》，目标是明年3月读完""记录一句摘录到《三体》：给岁月以文明"）；单测覆盖进度匹配与摘录长度限制。

### 7.5 工作量

摘录域后端 1 + 摘录页签前端 0.75 + tool+handler 1 + 登记单测联调 0.5 ≈ **3 人日**。

## 8. family_inventory 家庭库存（M4）

### 8.1 设计原则

全新领域，**整体同构家庭药箱**（`px_medicine`/`px_medicine_flow` + `MedicineExpiryTask`，V1.9.6 已验证的流水驱动模型）：流水是唯一事实来源，`current_stock` 为事务内冗余列；纠错一律走 adjust。与药箱的差异仅在：品类为食材/日用品、数量用 DECIMAL(10,2)（支持 0.5 盒）、与购物 checkout 打通。

### 8.2 数据库变更（V1.9.11__family_inventory.sql）

**px_inventory_item 库存项**

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| id | BIGINT PK AUTO_INCREMENT | |
| name | varchar(100) NOT NULL | 名称 |
| unit | varchar(20) | 单位（袋/瓶/盒/个） |
| category | varchar(50) | 字典 `px_inventory_category`：食材、调料、饮品、零食、日用品、其他 |
| location | varchar(50) | 字典 `px_inventory_location`：冰箱、冷冻、橱柜、储物间、其他 |
| expiry_date | date NULL | 保质期至（可空，日用品可不填） |
| low_stock_threshold | DECIMAL(10,2) NOT NULL DEFAULT 0 | 低库存阈值，0=不预警 |
| current_stock | DECIMAL(10,2) NOT NULL DEFAULT 0 | 当前库存（流水冗余列，事务维护） |
| remind_stage | varchar(8) | 已触发效期级别 d90/d30/d7/expired，防重发 |
| low_stock_last_time | datetime | 上次低库存提醒时间 |
| status / remark / del_flag / 审计字段 | | 常规；@DataScopeSelf(module="inventory") 依赖 create_by |

索引：`idx_name`、`idx_expiry_date`、`idx_category_location`。

**px_inventory_flow 库存流水**：id、item_id（索引）、type（purchase/use/dispose/adjust）、quantity DECIMAL(10,2) 带符号、source_type（manual/shopping_batch/ai）、source_id（如结算批次 id）、flow_time、remark、create_by/create_time。流水不可删除。

**附带**：字典两条（同 V1.9.6 幂等写法）；sys_menu「家庭库存」C 菜单（component `px/life/inventory/index`、perms `life:inventory:*`、`is_app='1'`、`app_path='/pages_life/inventory/index'`）+ 4 个 F 按钮权限；sys_job `inventoryExpiryTask.scan`（cron `0 0 8 * * ?`，默认暂停）；sys_config `inventory.remind.level.days=90,30,7`、`inventory.webhook.url=''`。

### 8.3 后端设计

- `pnkx-life` 新增 `PxInventoryItem/PxInventoryFlow` po+mapper+service；`PxInventoryFlowServiceImpl` 同构药箱（写流水与 current_stock 同事务、库存不足拒绝、adjust 传目标库存算差值）；数据权限 `@DataScopeSelf(module="inventory")`。
- `pnkx-admin/web/controller/life/` 新增 `PxInventoryController`（`/admin/inventory`：list/{id}/POST/PUT/DELETE/overview/expiryCalendar）与 `PxInventoryFlowController`（`/admin/inventoryFlow`：list/POST），同构药箱 API 形状。
- **购物打通**：`ShoppingActionService.checkout`（L117-181）结算事务内新增入库联动——checkout 请求体加 `stockIn: [shoppingItemId...]`，勾选条目按名称归一（NFKC，同 `ShoppingWorkflowService` group_key 思路）匹配本人库存项：命中则写 purchase 流水（quantity=条目数量），未命中则新建库存项+首条流水；联动失败整体回滚（同 createExpense 联动语义）。前端购物结算弹窗加「买入并入库」勾选列。
- **效期提醒**：`pnkx-quartz` 新增 `InventoryExpiryTask.scan`（同构 MedicineExpiryTask：分级推进才发、低库存 7 天间隔），投递同构 `PxMedicineRemindServiceImpl.deliver`（邮件+webhook+站内 `px_life_notification` channel='inventory'）。

### 8.4 AI 层设计

- `InventoryManageHandler implements ConfirmableIntentHandler`：

  ```
  promptDescription: 管理家庭库存：登记买入、记录取用、盘点校正、查询库存与临期列表。写入需确认。
  slots: {"action":"add/use/adjust/list_expiry/query","name":"物品名","quantity":2,"unit":"盒","expiryDate":"yyyy-MM-dd","targetQuantity":3}
  约束：购物清单结算走 shopping_manage 的 checkout；本工具管库存余额本身。
  ```

  - `query/list_expiry` 只读（list_expiry 列 30 天内临期+已过期）。
  - `add/use/adjust`：按名称匹配本人库存项（唯一则直接用，多个列出让用户选，无则 add 新建）；use 量大于 current_stock 时草稿阶段即提示不足。
- 新执行工具 `operation/InventoryMutationTool`（supports `inventory.add/use/adjust`）：validate 校验名称≤100、数量>0 两位小数、use 时库存充足（for update）；run 写流水+事务维护 current_stock；use/dispose 可撤销（反向流水），add 可撤销（删项+流水）。

### 8.5 前端设计

- API：`src/api/px/life/inventory.js`（同构 medicine.js）。
- PC：`src/views/px/life/inventory/index.vue` + `components/{InventoryForm,FlowList,ExpiryCalendar}.vue`（同构药箱三弹窗），菜单走 sys_menu 动态路由。
- 移动端：`src/mobile/views/inventory/{index,detail,add}.vue`（同构 medicine 三页）；登记三处：`mobile/router/index.js` 静态路由、`router/map.js` 的 `UNIAPP_TO_M`（appPath）与 `M_TO_PC_EXACT`（回 `/mytool/inventory`）、`route-map.test.mjs` 断言；`views/function/index.vue` EMOJI_FALLBACK 加 🧺 兜底。
- 数据分组登记：`views/system/dataGroup/index.vue` visibilityOptions 加「库存」，`mobile/views/mine/family.vue` moduleLabels 加 `inventory`（存量群组 visibility_json 为 NULL 视为全开放，无需回填迁移）。

### 8.6 登记与测试

KEYWORDS 加「库存/冰箱里/临期」；isWriteIntent 加 `family_inventory`；三个 inventory.* code 补标签；目录行移入 rows（示例"冰箱里还有几盒牛奶""牛奶快到期了吗""采购结算时把鸡蛋牛奶入库"）；单测覆盖流水-库存一致性、checkout 联动回滚；`route-map.test.mjs` + e2e 补 case。

### 8.7 工作量

迁移 0.5 + 服务与控制器 1.5 + checkout 联动 1 + 效期任务 1 + PC 1.25 + 移动 0.75 + AI 层 1 + 联调回归 0.5 ≈ **6.5~7.5 人日**。

## 9. gift_plan 礼物准备（M4）

### 9.1 设计原则

新增极简「礼物想法」域承载 AI 建议（名称/关联纪念日/预算/状态），其余全部编排现有能力：纪念日窗口用 `CommemorationPreparationService.upcoming`（30 天内 occurrence + daysUntil + 提前 7 天 suggestedDueDate）、预算余额用 `getBudgetStatus`、记账联动复用 V1.2.4 的纪念日关联（分类含"礼物"自动匹配）。筹备 todo 不强推：页面提供「转为筹备事项」入口复用现有自动化模板 `commemoration_gift`。

### 9.2 数据库变更（V1.9.12__gift_idea.sql）

**px_gift_idea 礼物想法**

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| id | BIGINT PK AUTO_INCREMENT | |
| name | varchar(100) NOT NULL | 礼物名称 |
| recipient | varchar(50) | 送予对象 |
| commemoration_id | BIGINT NULL | 关联纪念日（可空），校验归属本人 |
| occurrence_date | date NOT NULL | 目标日期（纪念日当天），索引 idx_occurrence |
| budget_amount | DECIMAL(18,2) NULL | 预算金额 |
| status | varchar(20) NOT NULL DEFAULT 'idea' | 单向流转 idea→decided→purchased→given，允许跨级（如 idea→purchased、idea→given） |
| bookkeeping_record_id | BIGINT NULL | 实购后关联的记账单 |
| remark / del_flag / 审计字段 | | 常规；@DataScopeSelf(module="gift") 依赖 create_by |

### 9.3 后端设计

- `PxGiftIdea` po+mapper+`IPxGiftIdeaService`+Impl（CRUD + `updateStatus(id,status,bookkeepingRecordId)`）+ `PxGiftIdeaController`（`/giftIdea`：GET list?status=&from=&to=、POST、PUT、DELETE、PUT /{id}/status）。
- `GiftPlanHandler implements ConfirmableIntentHandler`：

  ```
  promptDescription: 规划礼物：结合近 30 天纪念日与当月预算，生成礼物建议并存为礼物想法，或查询、推进想法状态。
  slots: {"action":"suggest/add/list/status","name":"礼物","recipient":"对象","commemorationId":1,"budgetAmount":300,"ideaId":1,"status":"decided/purchased/given"}
  约束：纪念日本身用 commemoration_day 管理；筹备待办由纪念日筹备自动生成。
  ```

  - `suggest`（只读）：取 30 天内纪念日 + 当月预算 `getBudgetStatus` → AI 生成 2-3 条建议（名称+预算档位+是否超当月剩余额度的提示）→ 输出建议并引导"采纳第 N 条"。
  - `add`：草稿 `{"name","recipient","commemorationId","occurrenceDate","budgetAmount","operationPlanId"}`。
  - `status`：草稿带 ideaId + 新状态；purchased 时可选关联记账单号。
- 新执行工具 `operation/GiftIdeaMutationTool`（supports `gift.idea.create` / `gift.idea.status`）：validate 校验名称≤100、纪念日归属本人、状态枚举与单向流转合法性（允许跨级）；run 写行/改状态，均可撤销。

### 9.4 前端与登记

- API：`src/api/px/life/gift.js`。
- PC：`src/views/px/life/gift/index.vue`（按纪念日分组的想法列表 + 状态流转按钮 + 预算列 + 「转为筹备事项」跳转），菜单迁移同库存写法。
- 移动端：`src/mobile/views/gift/index.vue`；router 三处登记 + EMOJI_FALLBACK 加 🎁。
- 数据分组：visibilityOptions/moduleLabels 加 `gift`。
- KEYWORDS 加「礼物/送什么」；isWriteIntent 加 `gift_plan`；`gift.idea.create/status` 补标签；目录行移入 rows（示例"她生日快到了，预算300以内送什么好""把第2个建议存下来"）。

### 9.5 工作量

迁移+域服务 0.75 + 控制器 0.25 + PC 0.75 + 移动 0.5 + AI 层 0.75 + 联调 0.5 ≈ **3.5 人日**。

## 10. life_search 统一搜索（M4）

### 10.1 现状（领域近零新增）

`GET /admin/globalSearch`（`PxAdminController` L76-150）已覆盖 9 类（article/todo/diary/note/bookkeeping/commemoration/recipe/shopping/book）并归一为 `{type,id,title,subtitle,route,appRoute,createdAt,tags}`；`POST /admin/globalSearch/summary` 已有 AI 摘要；PC 顶栏 HeaderSearch 与移动端 `/m/search` 均已接入。**缺口**：搜索逻辑耦合在 Controller 内；medicine 与 webArticle 各自有 keyword 能力但未纳入。

### 10.2 设计

- 抽 `pnkx-admin/web/service/search/GlobalSearchService`：将 9 类查询与 `addSearchResult` 归一化原样迁入，Controller 与 AI handler 共用（行为等价，回归点为 HeaderSearch 与 /m/search）。
- 顺手纳入两类：medicine（复用 `PxMedicineMapper` keyword L64-66）、webArticle（复用 keyword + FULLTEXT L75-79），归一化 route/appRoute 对齐现有条目写法。
- `LifeSearchHandler implements IntentHandler`（只读，无确认）：

  ```
  promptDescription: 跨模块搜索：笔记、日记、菜谱、账单、待办、书、库存、网页收藏等生活内容。
  slots: {"keyword":"关键词","type":"可选，限定某一类","limit":10}
  约束：查询预算/阅读/菜谱/日历的汇总视图用 life_catalog；收藏网页用 web_clip；搜索网页正文内容属于收藏域用 web_to_content。
  ```

  - handle：keyword 必填（缺则提示）→ `globalSearchService.search(q, type, limit)` → SSE 输出按类分组结果（每类前 3 条，标题+摘要+「可在 PC 顶栏搜索或 /m/search 跳转」）→ 追加 AI 一句话总结（复用 summary 的 aiClient.chat 模式，失败不影响结果输出）。

### 10.3 登记与测试

KEYWORDS 加「搜索/找一下」；目录行移入 rows（示例"帮我找写过丽江的日记和笔记"）；无需 toolCode/isWriteIntent；e2e 补「AI 里搜丽江」case（mock globalSearch）；抽 service 后跑 HeaderSearch 与 /m/search 手工回归。

### 10.4 工作量

抽 service 0.5 + 两类纳入 0.25 + handler 0.5 + 回归 0.25 ≈ **1.5 人日**。

## 11. 里程碑与工作量汇总

| 批次 | 工具 | 合计 |
| --- | --- | --- |
| M3（建议先行，均无新前端页面） | budget_manage(2) + bookkeeping_manage(2.5) + reminder_manage(3) | ≈ 7.5 人日 |
| M4-A（AI 层为主） | life_search(1.5) + web_to_content(2) + reading_manage(3) | ≈ 6.5 人日 |
| M4-B（新领域页面） | family_inventory(6.5~7.5) + gift_plan(3.5) | ≈ 10~11 人日 |
| **总计** | | **≈ 24~25 人日** |

顺序建议：M3 三个都只动 AI 层与提醒引擎，风险低收益快，可先行；family_inventory 是唯一大块（含新页面与 checkout 联动），单独排期；life_search 最小，可穿插。

迁移版本分配：V1.9.9 reminder_repeat → V1.9.10 book_excerpt → V1.9.11 family_inventory → V1.9.12 gift_idea（按实际落地顺序顺延调整）。

## 12. 风险与翻转条件

| 风险点 | 影响 | 应对/翻转 |
| --- | --- | --- |
| reminder 滚动生成与每分钟 dispatch 的边界（月末 clamp、重复触发） | 提醒多发/漏发 | 单测覆盖月末与 weekday 边界；若滚动方案实测出问题，退化为「预生成未来 N 行一次性提醒」+0.5 人日 |
| family_inventory checkout 联动处于既有大事务内 | 结算变慢或回滚面扩大 | 与 createExpense 联动同位置实现保持语义一致；若实测事务过长，拆为结算完成后同事务内同步写流水（仍是同事务）或降级为结算后手动入库按钮，±0.5 人日 |
| web_to_content 长文转换质量 | >6000 字网页转换残缺 | 截断+注明已沿用 content_publish 阈值；如需长文完整转换，复用 webArticle 分段汇总（analyzeLongArticle 模式）+0.5 人日 |
| 意图划界（bookkeeping vs bookkeeping_manage、web_clip vs web_to_content vs life_search） | 误路由到错误工具 | 各 promptDescription 写明划界并在 buildPrompt 约束行补充分流规则；上线后观察 px_ai_operation_log 的 intent 命中，必要时调 KEYWORDS |
| gift_idea 与纪念日筹备（preparation）职责重叠认知 | 用户困惑两套数据 | 文档与页面文案明确：gift_idea 存「送什么」，preparation todo 存「什么时候准备」；两者经页面按钮衔接 |
| 通用查重误报（同日同金额是常见合法情形） | 用户误删正确账单 | duplicates 输出只列疑点不自动删；删除必经确认，且可撤销（快照重插） |
