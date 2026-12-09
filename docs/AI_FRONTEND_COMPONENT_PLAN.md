# AI 前端组件完善建议

日期：2026-12-09。状态：已按用户后续指令开始实现；当前完成范围见文末实现进展。

## 实施前基线

项目已安装 vue-element-plus-x 2.0.3（本轮核查时），全局注册。PC 聊天和悬浮助手已使用 BubbleList、Prompts、Thinking，悬浮助手还使用 XSender 与 Welcome；移动 Web 多为自定义消息和输入组件。Vue 3.5.38、Element Plus 2.14.2 满足当前包声明的 peerDependencies。

## 可用组件与业务场景

| 优先级 | 组件 | 用途 | 接入边界 |
| --- | --- | --- | --- |
| 高 | XSender | 统一 PC、移动 Web、悬浮助手的输入；容纳模型、思考开关、附件入口、发送和停止 | 停止按钮需接请求取消，不是仅切换 loading |
| 高 | ThoughtChain | 展示查询预算、搜索笔记、生成草稿等实际阶段及成功/失败 | 后端补工具开始/结束事件；只展示业务进度，不展示内部推理 |
| 高 | Bubble / BubbleList | 统一消息、流式展示和滚动；插槽承载计划卡、复制和重试 | 保留现有 SSE 计划事件与授权边界；移动端需验证键盘、滚动和安全区 |
| 中 | Conversations | 会话列表、按日期分组、菜单接入重命名/删除、滚动加载 | 复用服务端历史接口；菜单能力需对应业务接口 |
| 中 | Welcome / Prompts | 账本、笔记、库存等页面给出相关快捷任务 | 依据实际可用工具展示，不提供未开放操作 |
| 中 | Thinking | 区分理解需求、等待模型等等待状态 | 状态来自实际请求生命周期，不伪造进度 |
| 后续 | Attachments / FilesCard | 选择、展示和移除小票、截图、文档等附件 | 同时建设后端上传、识别与解析，单加组件不等于具备识图能力 |
| 后续 | useXStream / XRequest | 评估请求与流式生命周期封装 | 现有 SSE 已支持计划事件和取消，替换前验证协议兼容收益 |

## 建议实施顺序

1. 统一 XSender，补停止生成、失败保留输入、重新发送。
2. 用 ThoughtChain 展示真实工具进度，例如“已查询预算 → 已找到笔记 → 正在整理草稿 → 待用户确认”。
3. 统一 BubbleList 与消息操作，复用现有 ChatPlanCard；业务执行仍由服务端确认与版本检查决定。
4. 替换会话列表、优化按场景的快捷任务。
5. 有后端能力时再开放附件。

前三项优先改善实际交互。原规划阶段暂缓 UI 改造；现按用户后续指令实施，继续沿用已有依赖。

## 备选与取舍

- 当前优先沿用 Element Plus X，避免多套组件体系。
- Ant Design X Vue 可覆盖 AI 对话，但需要 Ant Design Vue。
- shadcn-vue AI Elements 提供可复制的交互模式，适合作为设计参考。

## 参考

- [Element Plus X v2](https://v2.element-plus-x.com/en/guide/introduce.html)
- [XSender](https://v2.element-plus-x.com/en/components/xsender/)
- [BubbleList](https://v2.element-plus-x.com/en/components/bubbleList/)
- [Conversations](https://v2.element-plus-x.com/en/components/conversations/)
- [Attachments](https://v2.element-plus-x.com/en/components/attachments/)
- [Ant Design X Vue](https://github.com/wzc520pyfm/ant-design-x-vue)
- [shadcn-vue AI Elements](https://www.shadcn-vue.com/docs/ai-elements)

## 2026-12-09 实现进展

用户已要求开始实现，本文顶部“暂不实施”的状态由本节取代。实现位于当前工作区，未提交、未发布。

- PC 聊天、移动 Web、悬浮助手共用 `ChatSender`（XSender）、`ChatMessages`（BubbleList / ThoughtChain / Thinking）与 `useChatGeneration`。模型与思考开关移到输入区；适配模型列表接口的 `rows` 返回格式。
- 停止按钮接通 AbortController，取消 fetch 与流读取；保留已收到的文本。失败或停止恢复原问题，不覆盖用户正在编辑的新输入；可复制与重新发送。确认操作中断后提示核对操作计划，不提供自动重放确认。
- AgentScope 的查询与草稿工具发送 `tool-progress` SSE 事件，字段为 `id/title/status`。只发送固定业务标题及真实状态，不发送参数、工具正文或内部推理。旧 handler 没有阶段事件时仅展示真实等待状态。
- 继续解析原有 `operation-plan`，保留各端 ChatPlanCard、服务端确认及版本检查。请求绑定发起时的消息数组与会话，避免迟到分片写入其他会话。
- PC 会话使用 Conversations，支持按最后消息日期分组、删除、滚动分页、读取更早消息和加载失败重试。`GET /ai/chat/sessions` 新增可选 `beforeId` 和 `lastTime` 字段，默认仍返回最近30个会话；消息继续复用原有 `beforeId` 接口。没有重命名接口，因此菜单暂不开放重命名。
- 快捷任务从服务端已注册工具中选择；悬浮助手按来源页面优先显示相关任务。注册状态仍不替代服务端执行权限检查。
- 附件暂不开放，继续等待上传、识别与解析能力；沿用现有 SSE，没有替换 useXStream / XRequest，没有新增或升级依赖。

停止生成只表示客户端停止请求和接收回复，不等同撤销服务端操作；服务端已在执行的模型或工具调用可能继续到完成或超时。操作结果以服务端计划状态为准。

验证范围及限制见 [AI 前端组件自测记录](AI_FRONTEND_COMPONENT_SELFTEST.md)。
