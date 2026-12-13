<div align="center">
  <img src="pnkx-ui/public/pwa-192.png" alt="PNKX logo" width="88" height="88" />
  <h1>PNKX · Pei你看雪</h1>
  <p><strong>个人博客、生活管理与 AI 助手，集中在一个可自托管的项目里。</strong></p>
  <p><a href="README.md">English</a> · <strong>简体中文</strong></p>
  <p>
    <a href="https://pnkx.top/"><img src="https://img.shields.io/badge/PNKX-Blog-4285F4" alt="Public blog" /></a>
    <img src="https://img.shields.io/badge/Java-21-ED8B00" alt="Java 21" />
    <img src="https://img.shields.io/badge/Spring%20Boot-3-6DB33F" alt="Spring Boot 3" />
    <img src="https://img.shields.io/badge/Web-Vue%203%20%7C%20Nuxt-42B883" alt="Vue 3 and Nuxt" />
    <img src="https://img.shields.io/badge/Mobile-uni--app-249F83" alt="uni-app" />
  </p>
  <p><a href="docs/FEATURES.md"><strong>功能手册与界面截图</strong></a></p>
  <img src="docs/screenshots/workbench.jpg" alt="PNKX 生活工作台，演示数据" width="100%" />
</div>

---

## 项目概览

PNKX 把公开博客和登录后使用的个人／家庭工作区分开。博客由 Nuxt 单独提供；工作区包含桌面后台和手机网页，另有独立的 uni-app 工程用于打包 App、小程序和 H5。功能入口会随客户端、角色权限和部署配置而变化。

## 功能亮点

- **个人博客**：管理文章、归档、相册、视频、资源分享、留言和友链；后台还提供访客统计和邮件订阅。
- **财务与日程**：收支、账户、分类、预算、周期记账、待办、提醒和家庭日历。
- **家庭生活**：购物清单、菜谱、膳食、库存、药箱、订阅、纪念日和礼物。
- **个人知识库**：写日记、整理和分享笔记、管理阅读进度与摘录、收藏网页和订阅 RSS。
- **AI 助手**：查询、分析与生成草稿；支持的业务写入和导出需要确认，能用哪些工具取决于模型、开关和权限。

## 截图与文档

[打开图文功能手册](docs/FEATURES.md) 查看每个模块的用途、入口、操作和使用限制。工作区截图由真实界面加载演示数据生成，不截取生产账号。

| 博客前台 | 手机网页 | AI 助手 |
| :---: | :---: | :---: |
| [博客首页](docs/screenshots/blog-home.jpg) | [生活功能入口](docs/screenshots/life.jpg) | [AI 对话界面](docs/screenshots/assistant.jpg) |

## 项目结构

| 目录 | 用途 | 技术 |
| :--- | :--- | :--- |
| `pnkx-admin/` | API、业务模块、AI 与定时任务 | Java 21、Spring Boot 3、Maven、MySQL、Redis |
| `pnkx-ui/` | 桌面后台和 `/m` 手机网页 | Vue 3、Vite、Element Plus |
| `pnkx-client/` | 博客前台 | Nuxt、Vue、pnpm |
| `pnkx-uniapp/` | 独立的 App／小程序／H5 工程 | uni-app、HBuilderX |

## 本地运行

准备 JDK 21、Maven、MySQL、Redis，前端使用 Node.js 22.22.2（22.x）或博客工程 `engines` 允许的更新版本，并按 `pnkx-client/package.json` 指定的版本准备 pnpm。

**数据库前置条件：** 新环境先导入兼容的 RuoYi／PNKX 脱敏基础库，再启动后端。仓库里的 Flyway 脚本只负责增量升级，**不能从空库初始化**。基础库请向维护者获取，数据库连接和密钥不要提交。

**后端**（先按[后端配置文件](pnkx-admin/pnkx-admin/src/main/resources/application.yml)设置数据库、Redis 与令牌密钥）：

```bash
cd pnkx-admin
mvn -DskipTests package
java -jar pnkx-admin/target/pnkx-admin.jar
```

**桌面后台／手机网页**（从仓库根目录另开终端）：

```bash
cd pnkx-ui
npm ci
npm run dev
```

**博客前台**（从仓库根目录另开终端，先把开发环境的 API 指向你的后端）：

```bash
cd pnkx-client
pnpm install --frozen-lockfile
pnpm dev
```

需要打包 App、小程序或 H5 时，用 [HBuilderX](https://www.dcloud.io/hbuilderx.html) 打开 `pnkx-uniapp`。发布前按目标平台配置凭证并核对发行要求。

## 许可

子项目以各自提供的许可证为准，例如 [pnkx-uniapp](pnkx-uniapp/LICENSE)。不要把子项目的许可视为整个仓库的授权。
