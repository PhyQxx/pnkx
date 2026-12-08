# 记一笔 v1 · 强制移动端与本地图标补验

需求修订为 `PNKX-记一笔与应用图标-v1.md`。工作区分支为 `PhyQxx/pnkx-ui-m-quick-entry-icons`。接手时工作树干净，HEAD 为 `fc92dac2fdca17ff7f7df4d76d889fff8a0ae4b6`，原实现为 `7b8930eac01b3c7bd240317d576017721c9664f2`。本轮修复和测量脚本在 `322182c8899aa067d48e7e95301b6c1c64429b77`。原 34 项覆盖详见[自测报告](MOBILE_QUICK_ENTRY_ICONS_SELFTEST.md)。

## AC-01、AC-02 · 768×900 同屏与备注可达

Chromium 以 `localStorage['pnkx-force-mode']='mobile'` 直接打开 `/m/bookkeeping/record/add`，使用模拟业务接口。亮暗主题各测支出、收入和转账。外壳宽度取 MobileLayout 主区 `.m-app__main`，内宽取表单和键盘共用的 `.add-record__frame`。

| 测量对象 | 左边界 | 右边界 | 宽度 |
| --- | ---: | ---: | ---: |
| 视口 | 0 | 768 | 768px |
| 移动外壳主区 | 44 | 724 | 680px |
| 表单和键盘的内容框 | 104 | 664 | 560px |
| 内容框内的表单与键盘 | 105 | 663 | 各 558px，内容框左右各有 1px 边框 |

六组场景的文档、页面、表单和键盘 `scrollHeight - clientHeight` 都为 `0px`。滚轮和 Chromium 触摸滑动前后，窗口、文档、外壳、表单和键盘的纵向偏移均为 `0px`。启用的主屏操作位于可视区内。键盘顶边为 `679px`，备注底边在支出、收入为 `330px`，在转账为 `266px`。六组均实际点击备注、输入两行并点完成，主屏显示第一行，数字键盘恢复，焦点回到备注入口。

- 支出 [亮色](evidence/mobile-quick-entry-v1/add-768x900-light-支出.png) · [暗色](evidence/mobile-quick-entry-v1/add-768x900-dark-支出.png)
- 收入 [亮色](evidence/mobile-quick-entry-v1/add-768x900-light-收入.png) · [暗色](evidence/mobile-quick-entry-v1/add-768x900-dark-收入.png)
- 转账 [亮色](evidence/mobile-quick-entry-v1/add-768x900-light-转账.png) · [暗色](evidence/mobile-quick-entry-v1/add-768x900-dark-转账.png)
- 测量和交互断言见[专项日志](evidence/mobile-quick-entry-v1/acceptance.txt)。

### 同规格缺陷复测

| 缺陷 | 接手版本复现 | 修复与结果 |
| --- | --- | --- |
| BUG-001 · AC-04 | 响应有「最近使用」子项但没有一级分类时，宫格误判为空，隐藏「全部分类」。 | 空态按全部可选分类判断。由第四格打开「最近使用」，图标为 `clock-o`，选择后更新当前分类。通过。 |
| BUG-002 · AC-01 | 只有一项一级分类时，「全部分类」落在第二格。 | 将入口固定在第四列。单一级分类和仅有最近使用两种布局均通过。 |

补充断言在修复前为 40/42，失败两项对应上表。修复后专项 42/42，单测 100/100，既有记账和交互 Playwright 回归 20 通过、20 按项目配置跳过。生产构建通过，预缓存 592 项。ESLint 0 错误，218 条既有警告。

## AC-04、AC-05 · 实库查询与浏览器回放

在本机 MySQL 8.4.11 的两个 `pnkx` 实例执行 `START TRANSACTION READ ONLY`、`SELECT`、`ROLLBACK`。查询后恢复原有容器的停止状态。分类查询按 `del_flag=0` 核对收支层级和已有账目关联。菜单按 `is_app=1` 查询，并用 `parent_id` 左联父菜单。

| 实例 | 分类数据 | 应用菜单 |
| --- | --- | --- |
| 开发库 `127.0.0.1:3306` | `px_bookkeeping_classification` 与 `px_bookkeeping_record` 均缺表。 | `sys_menu` 共 21 行，均 `is_app=1`。全表按菜单、父菜单名称及 `path/app_path` 查得情侣空间、情侣卡券和纪念日相关菜单 0 行。 |
| 验收库 `127.0.0.1:13399` | 活跃分类 4 行。支出 2、收入 1、转账 1，全部为 `type_level=1`，父分类 ID 均为空。三条收支分类都有活跃账目关联。 | `sys_menu` 共 54 行，50 行 `is_app=1`。同样的情侣空间、卡券、纪念日查询为 0 行。50 行里 29 行的图标值为 `#`，图片 URL 0 行。 |

浏览器回放保留验收库查出的 `type_icon`、`sys_menu.icon`、菜单 ID 与路由值。回放在 Playwright 内组装接口响应，登录和其他接口由测试响应提供，所有请求留在本机。最近使用结果来自库内账目关联的只读投影，账号鉴权、权限裁剪和真实 HTTP 序列化未覆盖。

- **分类**。支出「餐饮」`id=2`、「日用品」`id=4` 与收入「工资收入」`id=1` 的存储值都是乱码字符序列。亮暗主题的最近使用子项和选中行均回退到 `bill-o`，分组使用 `clock-o`。可从第四格选择子项。「日用品」和「工资收入」均通过选中断言。见[亮色支出](evidence/mobile-quick-entry-v1/sql-replay-recent-1-light.png)、[暗色收入](evidence/mobile-quick-entry-v1/sql-replay-recent-0-dark.png)。
- **生活助手普通应用**。`menuId=35/39/44/37/55` 的 `tool`、`shopping`、`star`、`link`、`money` 均加载对应资源。`menuId=7` 的 `first-aid-kit` 回退到 `apps-o`。亮暗主题均可由 `menuId=35` 跳到 `/m/life-manager`。截图保留了验收库中部分菜单名称已经乱码的现状。见[亮色](evidence/mobile-quick-entry-v1/sql-replay-function-light.png)、[暗色](evidence/mobile-quick-entry-v1/sql-replay-function-dark.png)和[浏览器回放结果](evidence/mobile-quick-entry-v1/sql-replay.ndjson)。
- **情侣空间**。两库均缺实际菜单行。情侣卡券 `kaquan`、原路由 `/m/card`、刷新换图、URL 加载和失效回退继续由专项模拟用例覆盖。

实库 HTTP 未联通。本机 `8068` 的匿名分类和菜单接口返回业务 401，运行时配置指向非本地数据库，未用于认证或取数。证实端到端还需要绑定授权本地库的后端与测试会话，以及本地库中的有效一级和二级分类图标、情侣空间应用和可用／失效图片 URL 样本。实库 `RecordCard` 联表字段和实际图标换值刷新也未覆盖。移动实机的系统键盘与安全区表现仍未验证。

## 复跑

在 `pnkx-ui` 下执行。`QUICK_ENTRY_EVIDENCE_DIR` 可选，用于生成 768×900 的六张截图。

```sh
QUICK_ENTRY_EVIDENCE_DIR=/tmp/pnkx-quick-entry-v1 node scripts/verify-quick-entry-icons-acs.mjs
npm run test:unit
E2E_WEB_PORT=14180 E2E_MOCK_PORT=14181 npm run test:e2e -- tests/e2e/03-bookkeeping.spec.mjs tests/e2e/12-interaction-batch1.spec.mjs
npm run build
npm run lint
```
