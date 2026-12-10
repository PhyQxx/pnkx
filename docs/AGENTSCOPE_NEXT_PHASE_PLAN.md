# AgentScope 结合点第二批实施清单

日期：2026-12-11。前置：A0–A6 与 A2b 已全部实施（见 AGENTSCOPE_CAPABILITY_EXPANSION_PLAN.md §16.4）。
本文为第二轮结合点开发清单，开发完成后随批次更新状态。

## 一、完善已有功能

| # | 项目 | 方案 | 状态 |
|---|---|---|---|
| 1 | 知识检索标题盲点 | 索引时标题并入块头部文本；检索 SQL 增加标题 LIKE 匹配 | 已完成（2026-12-11） |
| 2 | 知识来源扩源 | custom_reply（scope=public）与 web_article（scope=user）adapter + rebuild 支持 + 领域事件挂钩 | 已完成（2026-12-11） |
| 3 | 普通聊天收敛运行层 | ChatProfile（无工具纯对话）+ 运行层 token 增量事件协议（AI_RUN_EVENT 新增 text-delta）+ ChatHandler 迁移 | 待开发（需协议扩展，单列批次） |
| 4 | 知识问答多轮化 | sessionId 绑定最近 3 轮 QA 注入上下文（内存态，重启丢失可接受） | 已完成（2026-12-11） |
| 5 | 偏好注入 KnowledgeProfile | response.length/response.style 偏好注入知识问答 system 消息；注册表扩键 | 已完成（2026-12-11） |
| 6 | 向量索引覆盖率监控 | /ai/knowledge/vector-coverage：有文本无向块统计 | 已完成（2026-12-11） |
| 7 | 网页转内容 Schema 化 | WebToContentHandler.generate 的自由 JSON 提示词改 StructuredAiService（web.convert.* Schema），失败回退原路径 | 已完成（2026-12-11，web.convert.v1） |
| 8 | 日记情绪分析结构化 | diary.mood.v1 Schema（moodScore/themes/suggestions）+ V1.9.27 趋势表 + 分析入口落库 | 已完成（2026-12-11） |
| 9 | 报告要点摘要推送 | 报告成功后提取 3 条要点 → 站内通知 | 已完成（2026-12-11，复用 diary.mood.v1 summary，失败静默不阻断报告） |
| 10 | Middleware 收敛 | 包装器逻辑收敛到 MiddlewareBase（纯重构） | 暂缓（登记为持续重构项，行为不变收益低） |

## 二、创建新功能

| # | 项目 | 方案 | 状态 |
|---|---|---|---|
| 1 | 财务异常与订阅检测 | 定时任务（sys_job 手动注册）：当月账单 → finance.anomaly.v1（重复扣款/涨价/异常大额）→ 结果表 + 站内通知 | 已完成（2026-12-11，V1.9.27；sys_job 注册为用户操作项） |
| 2 | 纪念日活动规划 | A4 依赖边扩展：commemoration.create.sourceId → gift.idea.create.commemorationId（先验证 gift 幂等回执） | 已完成（2026-12-11，集成测试 DependentPlanExecutionTest.纪念日到礼物想法依赖链路 通过） |
| 3 | 阅读目标追踪 | 定时任务：reading.goal 偏好用户 → 读书进度 → 结构化进度报告 → 站内通知 | 已完成（2026-12-11，AiInsightService.trackReadingGoals） |
| 4 | 报告定期问答摘要 | 报告成功后 3 条要点摘要 → 站内通知（随 #一.9 一并交付） | 已完成（2026-12-11） |

## 三、底层完善

| # | 项目 | 说明 | 状态 |
|---|---|---|---|
| 1 | embedding 端点探针 | 需配置真实端点后实测（非开发） | 待用户配置 |
| 2 | A2b 召回评估 | 上线后跑评估集对比（验收类） | 待评估 |

## 约束（不做清单）

- 日记/药箱内容入知识索引：敏感域，需独立授权设计
- 多 Agent 协作：文档 §3.1 首期不做
- 渠道消息作为计划确认凭证：§9.1 不做
- Middleware 收敛风险高收益低：暂缓
