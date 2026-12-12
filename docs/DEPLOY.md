# Pnkx 部署指南

本文档说明四个子项目的部署依赖与配置项。**所有敏感凭据一律通过环境变量注入，代码与配置文件中不再保存任何默认密钥。**

## 架构与外部依赖

```
                    ┌─ pnkx-client (Nuxt 3, SSR 博客前台)
用户 ── nginx ──────┼─ pnkx-ui     (Vue 3 管理后台静态资源)
                    └─ pnkx-admin  (Spring Boot 3 / JDK 21 后端 API)
                                ├─ MySQL 8.x（Flyway 自动迁移建表）
                                ├─ Redis（登录态 / 验证码 / 限流 / 对话上下文）
                                └─ FTP（图片等静态资源存储）
pnkx-uniapp (uniapp 移动端，HBuilderX 发布 App/小程序/H5)
```

## 后端环境变量清单（pnkx-admin）

### 必填（缺失时启动失败或功能不可用）

| 变量 | 说明 | 缺失后果 |
|---|---|---|
| `TOKEN_SECRET` | JWT 签名密钥，**HS512 要求 ≥64 字符随机串** | 启动直接失败（fail-fast 校验） |
| `DB_URL` | MySQL JDBC 连接串 | 回退 127.0.0.1:3306/pnkx |
| `DB_USERNAME` / `DB_PASSWORD` | 数据库账号 | 回退 root/123456（仅适用本地开发） |
| `REDIS_HOST` / `REDIS_PORT` | Redis 地址 | 回退本机 6379 |

### 按需配置

| 变量 | 说明 | 默认 |
|---|---|---|
| `SERVER_PORT` | 服务端口 | 8068 |
| `WX_APPID` / `WX_SECRET` | 微信小程序登录凭据 | 空（微信登录不可用，启动告警） |
| `WEBHOOK_SECRET` | VoceChat Webhook 鉴权密钥（`X-Webhook-Secret` 头或 `X-Webhook-Signature` HMAC-SHA256 hex） | 空（无鉴权 + 告警日志） |
| `INTEGRATION_TOKEN` | 内部系统集成令牌（X-Integration-Token，绑定 userId=1） | 空（集成通道关闭） |
| `FTP_HOST` / `FTP_PORT` / `FTP_USERNAME` / `FTP_PASSWORD` | FTP 存储连接 | 本机/admin/空 |
| `MAIL_USERNAME` / `MAIL_PASSWORD` | QQ 邮箱 SMTP（注册激活 / 重置密码邮件） | 空（邮件功能不可用） |
| `SWAGGER_ENABLED` | Swagger 文档 | false（生产保持关闭） |
| `UNIPUSH_APPID` / `UNIPUSH_APPKEY` / `UNIPUSH_MASTERSECRET` | uniPush 2.0 App 离线推送三要素（DCloud 中心获取）；任一缺失时普通调度跳过 App 通道，显式重试返回失败 | 空（不推送） |
| `DRUID_STAT_ENABLED` / `DRUID_USERNAME` / `DRUID_PASSWORD` | Druid 监控台 | false 关闭 |
| `LOG_LEVEL` | com.pnkx 日志级别 | info |
| `PNKX_PROFILE` | 本地上传/分片暂存目录（数据库备份暂存在其兄弟目录 `<profile>-backup`） | /tmp/pnkx |
| `LOG_PATH` | 日志输出目录（logback） | ./logs |
| `AI_AGENT_READ_ONLY_ENABLED` | 查询 Agent 总开关 | true |
| `AI_AGENT_PLANNING_ENABLED` | 多步骤草稿；执行业务操作仍需用户确认 | true |
| `AI_AGENT_CONVERSATION_ENABLED` | 服务端会话状态、请求去重和上下文压缩 | true |
| `AI_AGENT_USER_IDS` | Agent 用户白名单，逗号分隔；`*` 为所有登录用户 | * |
| `AI_AGENT_MODEL_IDS` | 已验证 tool calling 的模型配置 ID，逗号分隔；当前业务库配置 5、4 已验证 | 5,4 |
| `AI_AGENT_SUPPLY_QUERIES_ENABLED` | 采购、库存、菜谱与餐饮计划的只读 Agent 工具；关闭后保留原处理器 | true |
| `AI_AGENT_FINANCE_QUERIES_ENABLED` | 财务明细/完整汇总、候选与疑似重复只读工具；关闭后保留原账单分析 | true |
| `AI_AGENT_SUPPLY_PLANNING_ENABLED` | 采购添加与餐饮创建草稿；要求查询、草稿和采购餐饮查询同时开放，执行业务操作仍需确认 | true |
| `AI_AGENT_EXTENDED_QUERIES` | 领域只读查询默认集合；药箱仍要求主动请求 | reminder,reading,medicine,assignment |
| `AI_AGENT_EXTENDED_PLANNING` | 领域草稿默认集合；仍受查询/草稿总开关及名单约束 | reminder,reading,finance,inventory,supply,assignment,export |

> 高德地图 IP 定位 key 不走环境变量：上线后在后台 **系统管理 → 参数设置** 中配置 `sys.amap.key`（Web 服务类型 key），留空则自动跳过高德定位。

AI 功能开关现在可在 **AI配置 → 功能配置** 页面维护，保存在系统参数 `ai.agent.features`，保存后新请求即时生效，无需重启。上表中的 `AI_AGENT_*` 环境变量仅作为首次保存前的默认值；已保存字段以页面配置为准。新增迁移 V1.9.16 随后端启动自动执行，详见 [AI 配置管理](AI_CONFIG_MANAGEMENT.md)。

### 生成强随机密钥示例

```bash
openssl rand -base64 64   # TOKEN_SECRET
openssl rand -hex 24      # WEBHOOK_SECRET / INTEGRATION_TOKEN
```

### 构建与运行

```bash
cd pnkx-admin
mvn -DskipTests package
java -jar pnkx-admin/target/pnkx-admin.jar
# 或 Docker（镜像基于 JRE 21）
docker build -t pnkx-admin . && docker run --env-file prod.env -p 8068:8068 pnkx-admin
```

Flyway 在首次启动时自动执行 `pnkx-admin/src/main/resources/db/migration` 下的迁移脚本；对已有旧库自动打 baseline。

**注意：Flyway 无法从空库建表。** 迁移链从 `V1.0.0` 开始即假定 RuoYi 基础表（`sys_config` 等）已存在，空库直接启动会报
`Table 'xxx.sys_config' doesn't exist`。新环境部署步骤：

1. 先导入一份基础库结构备份（含基础表与 `flyway_schema_history`；当前随维护者在仓库外备份目录归档，如需随仓库提供见版本发布 Checklist）；
2. 再启动应用，Flyway 把迁移补齐到当前版本（`SELECT version FROM flyway_schema_history` 核对）。

## 博客前台（pnkx-client，Nuxt 3）

- 依赖 Node ≥ 22.22.2（与 `pnkx-client/.nvmrc` 及 CI 的 Node 22 对齐；`package.json#engines` 同步约束）
- 包管理器：pnpm（项目 `.npmrc` 带 `shamefully-hoist=true`）
- 环境变量见 `.env.dev` / `.env.prod`：
  - `VITE_APP_BASE_URL`：后端 API 地址
  - `AI_EMBED_URL`：AI 聊天机器人 embed 地址（含 token，留空则不加载）

```bash
cd pnkx-client
pnpm install
pnpm build          # 生产构建（--dotenv .env.prod）
node .output/server/index.mjs
```

## 升级注意：Redis 会话缓存（fastjson2 切换）

v3.4.0 起后端 JSON 序列化统一为 fastjson2（`com.alibaba:fastjson` 1.x 兼容包已移除）。
新版序列化器已验证可读取旧版 fastjson 1.x 写入的 `@type` 格式（白名单限定 `com.pnkx.` 前缀），
但历史会话缓存跨大版本反序列化仍建议配合**一次发布窗口全站退出 / 清理 Redis 会话缓存**
（登录态 token 缓存 `login_tokens:` 等会因反序列化风险而失效重登）。

## 版本发布 Checklist（版本号统一）

发布新版本时以下版本号须一并更新并保持一致（当前统一为 `3.4.0`）：

| 位置 | 字段 |
| --- | --- |
| `pnkx-admin/pom.xml` | `<version>` 与 `<pnkx.version>` |
| `pnkx-admin/*/pom.xml`（11 个子模块） | `<parent><version>` |
| `pnkx-admin/pnkx-admin/src/main/resources/application.yml` | `version:` |
| `pnkx-ui/package.json` | `version`（`package-lock.json` 随 npm install 更新） |

核对命令：`grep -rn "3\.4\.0" --include=pom.xml --include=application.yml --include=package.json pnkx-admin pnkx-ui | grep -i version`

## 管理后台（pnkx-ui，Vue 3 / Vite）

```bash
cd pnkx-ui
npm install
npm run build       # 产物 dist/，任意静态服务器/nginx 托管
npm run lint        # ESLint（错误级 0 通过，警告级为存量迁移债）
```

开发时 `VUE_APP_BASE_API=/dev-api` 由 Vite 代理转发到 `http://localhost:8068`。

## 移动端（pnkx-uniapp）

- 包管理器：pnpm（仓库仅保留 `pnpm-lock.yaml`）
- 构建：HBuilderX 导入项目后发布（App / 小程序 / H5），CI 中仅做依赖一致性校验
- 微信小程序 AppID 已配置于 `manifest.json`

## nginx 参考要点

- `/prod-api` → 反代 `127.0.0.1:8068`（去前缀）
- WebSocket（`/websocket/**`）需 `Upgrade`/`Connection` 头透传
- 静态资源（`/ftp/`）可直接反代 FTP 服务器或 CDN

## 安全运维备忘

1. 所有曾入库的密钥（微信 appsecret、MySQL root、飞书 webhook、AI embed token）**视为已泄露**，需在对应平台重置后经环境变量注入；
2. 建议用 `git filter-repo` 清洗历史提交中的密钥；
3. 生产保持 `SWAGGER_ENABLED=false`、`DRUID_STAT_ENABLED=false`；
4. 登录接口有"账号+IP 连续失败 5 次锁 10 分钟"的 Redis 限流；
5. 数据库迁移由 Flyway 管理，禁止手工改表结构；
6. 内置定时任务（管理端「监控→定时任务」可调）：数据库自动备份（每日 03:00，FTP `pnkx-backup/` 保留 30 天）、周期记账生成（每日 08:30）、AI 生活周报（每周一 09:00）。

## Agent 业务工具完整扩展发布

本轮代码与本地验证完成，尚未执行真实库迁移或发布。发布前后核对 [完整交付清单](AI_AGENT_BUSINESS_TOOLS_PLAN.md#11-完整扩展交付2026-12-10)：

- 后端与管理端同时更新；用户手动触发 Jpom 构建。Flyway 顺序执行未应用的 V1.9.17（配置容量）、V1.9.18（个人导出）、V1.9.19（显式库存关联）、V1.9.20（书籍幂等键容量）。V1.9.16 菜单与功能参数迁移若尚未应用也须执行。不要手动重跑已执行迁移。
- 新领域配置缺失时沿用部署默认值，已有配置保存值不被迁移覆盖。发布后在 AI配置的功能 Tab 检查查询/草稿领域开关及用户、模型名单。
- 老菜谱和商品的库存关联为 NULL，不按名称回填。用新版本菜谱编辑页明确选择本人库存后，才进行库存/已有待购抵扣；旧客户端未携带已有库存关联时，食材全量覆盖会被拒绝并提示刷新。
- 采购工作流的来源指纹已包含餐次；升级前尚未执行的采购预览可能需要重新生成。不要删除旧计划表或强制跳过来源核验。
- 个人导出生成于确认之后，载荷保存在数据库，仅本人登录下载且重验来源权限；6 小时过期，小时任务清理过期载荷。JSON/CSV 最多 5000 条、367 天，超量须缩小范围。
- 回退优先关闭新领域查询/草稿或查询 Agent 总开关，保留表与已确认回执。不要以旧版应用覆盖新版本的菜谱关联或导出数据结构。
