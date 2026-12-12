# API 契约快照（TD-07）

`openapi.json` 是后端 `/v3/api-docs`（springdoc-openapi）的**离线快照**，作为
`pnkx-uniapp/tests/api-contract.test.js` 的契约基线：移动端 `api/**` 中声明的每个
接口都必须出现在快照里，防止后端改路径/删接口后移动端上线才报错。

## 何时刷新快照

后端发生以下任一变化后重新导出并提交：

- 新增 / 修改 / 删除任何 `@RequestMapping` 接口（含路径、方法、参数语义变化）；
- 升级 springdoc 或调整了 springdoc 分组配置。

## 如何导出

本仓库的迁移链无法从空库建表（最早迁移假定 RuoYi 基础表存在），导出时需要一份
基础结构备份（含 `flyway_schema_history`）。步骤（本地一次性 schema，结束即删）：

```bash
# 1. 恢复基础结构（结构备份 + flyway 历史，当前在维护者备份目录）
docker exec pnkx-test-mysql mysql -uroot -p<pwd> -e "create database pnkx_contract character set utf8mb4 collate utf8mb4_bin"
gunzip -c <备份目录>/schema.sql.gz | docker exec -i pnkx-test-mysql mysql -uroot -p<pwd> pnkx_contract
gunzip -c <备份目录>/ai-chat-and-flyway.sql.gz | docker exec -i pnkx-test-mysql mysql -uroot -p<pwd> pnkx_contract

# 2. 打包并启动（SWAGGER_ENABLED=true；TOKEN_SECRET 用一次性随机值；
#    Redis 指向独立 db 避免污染本地缓存；Flyway 启动时把迁移补齐到最新版）
cd pnkx-admin
mvn -DskipTests package
DB_URL='jdbc:mysql://127.0.0.1:3307/pnkx_contract?useSSL=false&allowPublicKeyRetrieval=true&characterEncoding=utf8' \
DB_USERNAME=root DB_PASSWORD=<pwd> SWAGGER_ENABLED=true SERVER_PORT=18081 TOKEN_SECRET=$(openssl rand -hex 32) \
java -jar pnkx-admin/target/pnkx-admin.jar --spring.data.redis.database=15 --pnkx.profile=/tmp/pnkx-contract-boot

# 3. 导出后停进程、删 schema、清理对应 Redis db
curl -s http://127.0.0.1:18081/v3/api-docs -o docs/api-contract/openapi.json
```

注意：`POST /logout` 由 Spring Security 的 LogoutFilter 处理（非 Controller），
天然不出现在快照中；契约测试对此有注释说明。

## 已知漂移登记

`tests/api-contract.test.js` 内维护 `knownDead` 清单：移动端声明但后端已不存在/已
迁移的接口（TD-07 首次快照发现 9 个，如 `/email/admin/*`、`/homepage/*`、
`/pxWebSocket/*`、`getNewestAppInfo` 等）。修复移动端调用前必须留在此清单，
新的失配会直接让测试失败。
