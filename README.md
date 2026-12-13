<div align="center">
  <img src="pnkx-ui/public/pwa-192.png" alt="PNKX logo" width="88" height="88" />
  <h1>PNKX · Pei你看雪</h1>
  <p><strong>A self-hostable personal blog, life organizer, and AI assistant.</strong></p>
  <p><strong>English</strong> · <a href="README.zh-CN.md">简体中文</a></p>
  <p>
    <a href="https://pnkx.top/"><img src="https://img.shields.io/badge/PNKX-Blog-4285F4" alt="Public blog" /></a>
    <img src="https://img.shields.io/badge/Java-21-ED8B00" alt="Java 21" />
    <img src="https://img.shields.io/badge/Spring%20Boot-3-6DB33F" alt="Spring Boot 3" />
    <img src="https://img.shields.io/badge/Web-Vue%203%20%7C%20Nuxt-42B883" alt="Vue 3 and Nuxt" />
    <img src="https://img.shields.io/badge/Mobile-uni--app-249F83" alt="uni-app" />
  </p>
  <p><a href="docs/FEATURES.md"><strong>Feature guide and screenshots (简体中文)</strong></a></p>
  <img src="docs/screenshots/workbench.jpg" alt="PNKX life dashboard with demo data" width="100%" />
</div>

---

## Overview

PNKX has a public blog and an authenticated workspace for personal and family records. The blog has its own Nuxt frontend. The workspace offers a desktop admin interface and mobile web pages, while the separate uni-app project targets app, mini-program, and H5 builds. Features can differ by client, permission, and configuration.

## Highlights

- **Publish and manage a blog.** Organize articles, archives, albums, videos, shared resources, guestbook entries, and friend links. The admin interface includes visitor analytics and email subscriptions.
- **Manage money and routines.** Record income and expenses, track accounts and budgets, configure recurring entries, and keep tasks, reminders, and calendar items in one place.
- **Organize family life.** Plan meals and purchases, track household inventory and medicine, and manage subscriptions, anniversaries, and gifts.
- **Keep a personal library.** Write a diary, organize and share notes, manage reading progress and excerpts, and save web articles and RSS sources.
- **Use AI with a confirmation step.** Ask for analysis or a draft. Supported writes and exports require your confirmation; available tools depend on model, feature settings, and permissions.

## Screenshots & documentation

See the [illustrated feature guide](docs/FEATURES.md) for module-by-module instructions and screenshots. The authenticated workspace screenshots use demo data rendered by the real UI, not production accounts.

| Public blog | Mobile web | AI assistant |
| :---: | :---: | :---: |
| [Home preview](docs/screenshots/blog-home.jpg) | [Life tools](docs/screenshots/life.jpg) | [Chat preview](docs/screenshots/assistant.jpg) |

## Repository layout

| Directory | Role | Stack |
| :--- | :--- | :--- |
| `pnkx-admin/` | API, business modules, AI and scheduled jobs | Java 21, Spring Boot 3, Maven, MySQL, Redis |
| `pnkx-ui/` | Admin desktop web and responsive workspace at `/m` | Vue 3, Vite, Element Plus |
| `pnkx-client/` | Public blog frontend | Nuxt, Vue, pnpm |
| `pnkx-uniapp/` | Separate App, mini-program, and H5 project | uni-app, HBuilderX |

## Run from source

Use JDK 21, Maven, MySQL, Redis, and Node.js 22.22.2 in the 22.x line (or a newer version allowed by the blog’s `engines`). Install the pnpm version specified in `pnkx-client/package.json`.

**Database prerequisite:** seed a compatible RuoYi/PNKX base schema before starting a new instance. The checked-in Flyway migrations are incremental and **do not initialize a blank database**. Obtain a sanitized baseline from the maintainer and keep credentials outside Git.

**Backend** (configure the connection settings and token secret first; see [backend configuration](pnkx-admin/pnkx-admin/src/main/resources/application.yml)):

```bash
cd pnkx-admin
mvn -DskipTests package
java -jar pnkx-admin/target/pnkx-admin.jar
```

**Workspace web** (from repo root, in a separate terminal):

```bash
cd pnkx-ui
npm ci
npm run dev
```

**Public blog** (from repo root, in a separate terminal; point the development API configuration at your backend):

```bash
cd pnkx-client
pnpm install --frozen-lockfile
pnpm dev
```

For app, mini-program, or H5 builds, open `pnkx-uniapp` in [HBuilderX](https://www.dcloud.io/hbuilderx.html). Verify platform credentials and distribution prerequisites before publishing.

## License

See the license where a subproject provides one (for example, [pnkx-uniapp](pnkx-uniapp/LICENSE)). Do not assume a root-level license applies to the whole repository.
