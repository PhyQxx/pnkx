# PNKX 功能手册 · Feature Guide

[English README](../README.md) · [简体中文 README](../README.zh-CN.md) · [公开博客](https://pnkx.top/)

PNKX 由公开博客、登录后的生活工作区，以及独立的 uni-app 多端工程组成。本手册按用户要做的事介绍入口与操作，不把后台管理能力误写成所有用户都能用的功能。

> **截图说明：** 工作台、手机网页和后台配置图拍自当前项目实际运行的 Vue 界面，使用本地测试夹具和演示数据，没有访问生产账号或验证真实业务写入。公开博客图为仓库此前保存的真实页面截图；与现网细节可能不同。部分子功能只有说明或所在模块的图，未单独截取 App／小程序、依赖外部服务的流程或每个弹窗。点击缩略图可放大。

## 目录

1. [平台与工作台](#platform)
2. [公开博客与内容管理](#blog)
3. [财务管理](#finance)
4. [日程、提醒和家庭关系](#family)
5. [采购、膳食与家庭物品](#household)
6. [日记、笔记、阅读和壁纸](#knowledge)
7. [AI、自动化与生活报告](#ai)
8. [系统管理与运维](#admin)

<a id="platform"></a>

## 1. 平台与工作台

手机网页使用 `/m`。桌面后台适合处理列表、批量维护和管理配置；独立的 uni-app 工程另行构建，不能把手机网页截图当作原生 App 或小程序的验收。

### 桌面工作台

**入口：** 工作台。

查看待处理事项和快捷入口。可从这里新建待办、写日记，或切到行动中心处理需要确认的事项。

<a href="screenshots/workbench.jpg"><img src="screenshots/workbench.jpg" alt="桌面工作台界面" width="800" /></a>

桌面工作台。

### 手机首页

**入口：** 手机网页 → 首页。

查看公告、近期提醒和待处理卡片；「生活助手」提供记账、写日记和加待办等快捷入口，菜单由后台配置。

<a href="screenshots/home.jpg"><img src="screenshots/home.jpg" alt="手机首页界面" width="252" /></a>
<a href="screenshots/hub.jpg"><img src="screenshots/hub.jpg" alt="生活助手快捷入口界面" width="252" /></a>

手机首页 · 生活助手快捷入口。

### 生活管家

**入口：** 手机网页 → 生活管家。

从一个入口打开家庭日历、菜谱、膳食计划、购物清单和报告。适合从一周餐单继续整理采购。

<a href="screenshots/life.jpg"><img src="screenshots/life.jpg" alt="生活管家界面" width="252" /></a>

生活管家。

### 全局搜索

**入口：** 手机网页 → 搜索。

按关键词和模块筛选文章、待办、账目、日记、笔记、书籍、菜谱、购物、药品、网页或库存。搜索结果受当前账号的可见范围限制。

<a href="screenshots/search.jpg"><img src="screenshots/search.jpg" alt="全局搜索界面" width="252" /></a>

全局搜索。

### 个人设置

**入口：** 手机网页 → 我的 → 应用设置。

切换明暗主题和桌面／手机网页形态，管理登录资料、密码、提醒渠道、家庭空间和 AI 偏好。

<a href="screenshots/settings.jpg"><img src="screenshots/settings.jpg" alt="个人设置界面" width="252" /></a>

个人设置。

<a id="blog"></a>

## 2. 公开博客与内容管理

[博客前台](https://pnkx.top/) 是公开阅读入口。登录后的桌面后台另有博客内容管理，访客不会因此看到个人生活记录。

### 文章、分类和归档

**入口：** 博客 → 首页／分类／归档。

按时间或分类浏览文章，打开详情阅读；后台可写草稿、编辑 Markdown 或富文本、管理发布、分类及标签。

<a href="screenshots/blog-home.jpg"><img src="screenshots/blog-home.jpg" alt="公开博客首页界面" width="800" /></a>
<a href="screenshots/blog-articles.jpg"><img src="screenshots/blog-articles.jpg" alt="公开博客文章列表界面" width="800" /></a>
<a href="screenshots/admin-articles.jpg"><img src="screenshots/admin-articles.jpg" alt="桌面后台的文章管理界面" width="800" /></a>

公开博客首页 · 公开博客文章列表 · 桌面后台的文章管理。

### 相册、视频与资源

**入口：** 博客 → 相册／视频／分享。

相册按集合展示图像，视频有自己的列表和详情页，资源分享用于整理可供访问的链接或内容；对应的维护入口在博客后台。

<a href="screenshots/admin-album.jpg"><img src="screenshots/admin-album.jpg" alt="桌面后台的相册管理界面" width="800" /></a>

桌面后台的相册管理。

### 留言、评论与友链

**入口：** 博客 → 留言／友链；文章详情。

浏览友站，使用留言板或文章互动入口；后台分别维护留言、评论及友链。留言等操作以部署开放规则为准。

### 站点维护与分发

**入口：** 桌面后台 → 博客相关菜单。

查看访问趋势和地域分布，维护邮件订阅，按站点配置生成 RSS、站点地图和社交分享卡片。新文通知依赖邮件服务可用。

<a href="screenshots/admin-analytics.jpg"><img src="screenshots/admin-analytics.jpg" alt="桌面后台的访客统计界面" width="800" /></a>
<a href="screenshots/admin-subscribe.jpg"><img src="screenshots/admin-subscribe.jpg" alt="桌面后台的邮件订阅管理界面" width="800" /></a>

桌面后台的访客统计 · 桌面后台的邮件订阅管理。

<a id="finance"></a>

## 3. 财务管理

先建立账户和收支分类，再记流水、设预算。转账是账户之间的移动，月度收支概览不把内部转账当作收入或支出。

### 生活账本与流水

**入口：** 手机网页 → 生活账本 → 记一笔／账目清单。

选择收支类型、账户、分类、日期和金额；按日期查看、编辑或导出流水。有需要时将消费与纪念日关联。

<a href="screenshots/finance.jpg"><img src="screenshots/finance.jpg" alt="生活账本与流水界面" width="252" /></a>
<a href="screenshots/records.jpg"><img src="screenshots/records.jpg" alt="按日期排列的账目清单界面" width="252" /></a>

生活账本与流水 · 按日期排列的账目清单。

### 账户、分类与资产

**入口：** 生活账本 → 账户管理；桌面后台 → 记账。

查看银行卡、现金等分组，维护账户和分类，查看汇总余额及账户流水。桌面端提供账户维护与汇总。

<a href="screenshots/accounts.jpg"><img src="screenshots/accounts.jpg" alt="账户、分类与资产界面" width="252" /></a>

账户、分类与资产。

### 统计、月账单与 AI 记账

**入口：** 生活账本 → 统计分析／账目清单；AI 助手。

看趋势和分类构成，导出账单。也可用一句话或批量文本生成记账候选，核对后再保存。

<a href="screenshots/statistics.jpg"><img src="screenshots/statistics.jpg" alt="统计、月账单与 AI 记账界面" width="252" /></a>

统计、月账单与 AI 记账。

### 预算

**入口：** 生活账本 → 预算管理。

按月设置总预算或分类预算，查看已用金额、剩余额和超支提示。

<a href="screenshots/budget.jpg"><img src="screenshots/budget.jpg" alt="预算界面" width="252" /></a>

预算。

### 周期记账

**入口：** 生活账本 → 周期记账。

为租金、工资、会员费等设置固定周期，跟踪账期和处理状态。遇到待确认账期，核对日期、实付金额和账户再处理。

<a href="screenshots/recurring.jpg"><img src="screenshots/recurring.jpg" alt="周期记账界面" width="252" /></a>

周期记账。

<a id="family"></a>

## 4. 日程、提醒和家庭关系

家庭协作依赖已配置的数据权限群组及成员关系，个人、共享、伴侣范围不应混用。

### 待办与任务分配

**入口：** 手机网页 → 待办事项；桌面后台 → 待办。

创建和编辑任务，设置状态、优先级、时间及标签，切换列表、看板或日历（依客户端而异）。协作任务可按权限分配给成员。

<a href="screenshots/todo.jpg"><img src="screenshots/todo.jpg" alt="待办与任务分配界面" width="252" /></a>

待办与任务分配。

### 提醒中心

**入口：** 首页 → 提醒中心。

查看待办、纪念日等提醒，管理独立的单次或重复提醒。站内、浏览器、邮件、App 等渠道取决于部署、偏好和授权，免打扰可在设置中维护。

<a href="screenshots/reminders.jpg"><img src="screenshots/reminders.jpg" alt="提醒中心界面" width="252" /></a>

提醒中心。

### 家庭日历

**入口：** 生活管家 → 家庭日历。

按日期集中看日程、待办和纪念日；部分家庭事件会按成员权限聚合。切换日期查看当天事件。

<a href="screenshots/calendar.jpg"><img src="screenshots/calendar.jpg" alt="家庭日历界面" width="252" /></a>

家庭日历。

### 家庭与情侣空间

**入口：** 应用设置 → 家庭与情侣空间；桌面后台 → 数据权限群组。

查看自己所属空间，群组管理者可按授权配置成员和可见范围。没有加入空间时，只显示个人范围内的内容。

<a href="screenshots/family.jpg"><img src="screenshots/family.jpg" alt="家庭与情侣空间界面" width="252" /></a>

家庭与情侣空间。

### 纪念日与准备事项

**入口：** 生活工具 → 纪念日。

维护日期和倒计时，为生日或纪念日准备待办，并可关联消费和礼物计划。

<a href="screenshots/anniversary.jpg"><img src="screenshots/anniversary.jpg" alt="纪念日与准备事项界面" width="252" /></a>

纪念日与准备事项。

### 礼物与情侣卡券

**入口：** 生活工具 → 礼物准备／情侣卡券。

礼物追踪预算和从想法到送出的状态；卡券可记录使用、确认、评分和历史。两者是独立功能。

<a href="screenshots/cards.jpg"><img src="screenshots/cards.jpg" alt="礼物与情侣卡券界面" width="252" /></a>
<a href="screenshots/gift.jpg"><img src="screenshots/gift.jpg" alt="礼物准备的状态和预算筛选界面" width="252" /></a>

礼物与情侣卡券 · 礼物准备的状态和预算筛选。

### 经期记录

**入口：** 生活工具 → 姨妈助手。

登记周期、切换日历和列表并查看统计。界面区分实测与预测；预测只用于记录参考，不用于医疗或避孕判断。

<a href="screenshots/cycle.jpg"><img src="screenshots/cycle.jpg" alt="经期记录界面" width="252" /></a>

经期记录。

<a id="household"></a>

## 5. 采购、膳食与家庭物品

典型流程：从菜谱安排一周餐食，把需要的食材加入购物清单；在确认采购记录后按实际情况入库。

### 购物清单与采购

**入口：** 生活管家 → 购物清单。

按清单管理采购项和进度，可设置采购日期，把采购事项带入待办。在有库存或账本联动时先核对本次写入内容。

<a href="screenshots/shopping.jpg"><img src="screenshots/shopping.jpg" alt="购物清单与采购界面" width="252" /></a>

购物清单与采购。

### 菜谱库与膳食计划

**入口：** 生活管家 → 菜谱库／膳食计划。

整理食材、份量与做法，将菜谱排进某天某餐；从计划整理所需采购项，也可维护实际用餐记录。

<a href="screenshots/recipes.jpg"><img src="screenshots/recipes.jpg" alt="菜谱库与膳食计划界面" width="252" /></a>
<a href="screenshots/meals.jpg"><img src="screenshots/meals.jpg" alt="按日期与餐次安排的每周膳食计划界面" width="252" /></a>

菜谱库与膳食计划 · 按日期与餐次安排的每周膳食计划。

### 家庭库存

**入口：** 生活工具 → 家庭库存。

按品类与位置查找物品，登记取用、补货和流水；关注临期及低库存提示。维护前确认当前空间。

<a href="screenshots/inventory.jpg"><img src="screenshots/inventory.jpg" alt="家庭库存界面" width="252" /></a>

家庭库存。

### 家庭药箱

**入口：** 生活工具 → 家庭药箱。

维护药品、归属成员、位置和有效期，查看低库存、已过期和临期分组；支持库存进出记录。这里是管理工具，不提供用药决策。

<a href="screenshots/medicine.jpg"><img src="screenshots/medicine.jpg" alt="家庭药箱界面" width="252" /></a>

家庭药箱。

### 订阅与续费

**入口：** 生活工具／相关客户端 → 订阅。

后端有周期扣费规则和账期处理，可用的客户端入口及微信订阅消息由部署决定。本手册未单独验证当前客户端的订阅页面，不把它与博客的邮件订阅混为一项。

<a id="knowledge"></a>

## 6. 日记、笔记、阅读和壁纸

记录、收藏与分享分开：创建一条个人笔记不会自动公开；分享前核对范围。

### 日记与心情分析

**入口：** 手机网页 → 我的日记 → 心情分析。

写日记、选择心情，按时间轴或日历回看，查看心情分布及走势。仅依据你的记录，不作健康诊断。

<a href="screenshots/diary.jpg"><img src="screenshots/diary.jpg" alt="日记与心情分析界面" width="252" /></a>
<a href="screenshots/mood.jpg"><img src="screenshots/mood.jpg" alt="日记心情分布与趋势界面" width="252" /></a>

日记与心情分析 · 日记心情分布与趋势。

### 笔记、文件夹与 Obsidian

**入口：** 手机网页 → 我的笔记／Obsidian。

用文件夹整理并编辑笔记；支持按授权分享。Obsidian 页面依赖相应集成配置，不等同于桌面 Codex 的长期记忆。

<a href="screenshots/notes.jpg"><img src="screenshots/notes.jpg" alt="笔记、文件夹与 Obsidian界面" width="252" /></a>
<a href="screenshots/obsidian.jpg"><img src="screenshots/obsidian.jpg" alt="Obsidian 文件树界面" width="252" /></a>

笔记、文件夹与 Obsidian · Obsidian 文件树。

### 书库、阅读和摘录

**入口：** 手机网页 → 我的书城。

按在读、已读和书架筛选，维护当前章、阅读进度与摘录；书籍格式和阅读界面依实际资源和客户端而定。

<a href="screenshots/books.jpg"><img src="screenshots/books.jpg" alt="书库、阅读和摘录界面" width="252" /></a>

书库、阅读和摘录。

### 网址收藏与 RSS

**入口：** 手机网页 → 网址收藏。

保存文章链接，按未读、星标、分类或标签筛选；RSS 入口可维护订阅源。

<a href="screenshots/articles.jpg"><img src="screenshots/articles.jpg" alt="网址收藏与 RSS界面" width="252" /></a>

网址收藏与 RSS。

### 壁纸图库

**入口：** 支持该功能的客户端 → 壁纸；桌面后台 → 壁纸管理。

浏览、收藏、点赞、分享及按文件夹整理壁纸；管理员维护素材和分类。

<a href="screenshots/wallpaper.jpg"><img src="screenshots/wallpaper.jpg" alt="桌面后台的壁纸与文件夹管理界面" width="800" /></a>

桌面后台的壁纸与文件夹管理。

<a id="ai"></a>

## 7. AI、自动化与生活报告

登录后可用的功能取决于账号、模型能力、权限范围和功能开关。聊天能回答问题不等于有权修改业务数据。

### AI 对话与业务草稿

**入口：** 手机网页 → AI 助手；桌面后台 → AI 对话。

通过流式对话查找信息、解析记账文本或提出待办、采购、阅读和库存等操作。先看草稿和操作计划，再决定是否确认；涉及导出同样要确认。

<a href="screenshots/assistant.jpg"><img src="screenshots/assistant.jpg" alt="AI 对话与业务草稿界面" width="252" /></a>

AI 对话与业务草稿。

### 知识问答、偏好与外部接入

**入口：** 应用设置 → 知识问答／AI 偏好；后台 → AI 配置。

对已启用且获授权的来源进行问答；偏好需确认后保存，也可清除。外部机器人接入、引用、表单式工具、模型和开关需管理员按实际部署配置。知识问答是可配置的功能，不宣称线上已开放。

<a href="screenshots/knowledge.jpg"><img src="screenshots/knowledge.jpg" alt="知识问答、偏好与外部接入界面" width="252" /></a>

知识问答、偏好与外部接入。

### 生活自动化

**入口：** 手机网页 → 生活自动化。

从模板配置纪念日前创建待办、膳食转购物或阅读计划等规则。先看试运行，再开启或手动执行，在记录中检查结果。

<a href="screenshots/automation.jpg"><img src="screenshots/automation.jpg" alt="生活自动化界面" width="252" /></a>

生活自动化。

### 生活报告与复盘

**入口：** 生活管家 → 生活报告。

查看周、月、年度生活记录，以及消费和心情等维度。可用时，从事实快照审阅建议、采纳后形成行动；不要把提议当成已写入的事实。

<a href="screenshots/reports.jpg"><img src="screenshots/reports.jpg" alt="生活报告与复盘界面" width="252" /></a>

生活报告与复盘。

### 个人数据导出

**入口：** 支持的导出入口／AI 助手。

按自己的权限创建导出请求、确认范围并下载；注意链接有效期，不把导出结果发到不适合的共享空间。

<a id="admin"></a>

## 8. 系统管理与运维

这些是管理能力，不是普通成员默认可用的菜单。不要用真实账号、密钥或备份文件做演示截图。

### 组织、权限与站内公告

**入口：** 桌面后台 → 系统管理。

维护用户、角色、菜单、部门、岗位、字典、参数、数据权限群组和站内公告。分开核对菜单权限与实际数据范围。

<a href="screenshots/admin-users.jpg"><img src="screenshots/admin-users.jpg" alt="管理员的用户列表界面" width="800" /></a>

管理员的用户列表。

### 文件、邮件、登录和版本

**入口：** 桌面后台 → 系统管理。

配置文件存储、上传、邮件、单点登录应用、App 版本与推送设备。上传能力包括分片及进度展示；对接服务前先配好凭证。

<a href="screenshots/admin-files.jpg"><img src="screenshots/admin-files.jpg" alt="后台文件树和编辑区域界面" width="800" /></a>

后台文件树和编辑区域。

### 任务调度、监控与 AI 观察

**入口：** 桌面后台 → 系统监控／AI 管理。

查看在线用户、缓存、服务器、登录及操作记录；在 Quartz 管理任务和执行记录。模型能力、AI 操作记录与可观测页面用于排查、核对耗时和用量。备份、推送和外部接口依赖环境配置。

<a href="screenshots/admin-jobs.jpg"><img src="screenshots/admin-jobs.jpg" alt="Quartz 定时任务列表界面" width="800" /></a>
<a href="screenshots/admin-ai.jpg"><img src="screenshots/admin-ai.jpg" alt="AI 可观测汇总界面" width="800" /></a>

Quartz 定时任务列表 · AI 可观测汇总。

### 开发工具与工具箱

**入口：** 桌面后台 → 系统工具；支持的客户端 → 工具。

后台提供代码生成、表单构建、接口文档和工具使用记录。独立 uni-app 工程还包含房贷、个税、今天吃什么、AI 拾取、汇率、日期计算和图片压缩等入口，具体取决于客户端版本。下图是后台代码生成，不是这些移动工具的截图。

<a href="screenshots/admin-tools.jpg"><img src="screenshots/admin-tools.jpg" alt="代码生成工具界面" width="800" /></a>

代码生成工具。

## 常用操作路径

- **第一次记账：** 先建账户和分类，再去「记一笔」，最后在「账目清单」核对。先记录，再看月度汇总。
- **安排下周餐食：** 在「菜谱库」备好菜谱，排进「膳食计划」，查看汇总食材，再补进购物清单。实际买到或领用后再更新库存。
- **用 AI 帮忙：** 先说目标和范围，例如「整理本周采购建议」。核对草稿上的对象、数值和范围，不让模型猜测应写进哪个账户或家庭。
- **配置提醒：** 创建一条无敏感内容的测试提醒，按当前客户端启用渠道，先确认能收到，再依赖该渠道跟踪日程。

[回到简体中文 README](../README.zh-CN.md) · [Back to English README](../README.md)
