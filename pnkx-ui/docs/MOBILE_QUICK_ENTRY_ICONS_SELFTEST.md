# 移动端记一笔无滚动重设计与图标数据化自测报告（Item 56 / 57）

## 1. 基线与提交信息

- **分支**：`PhyQxx/pnkx-ui-m-quick-entry-icons`（仅本地提交，未执行 `git push`，未改动 `dev-ui` / `main` 或锁文件）
- **基线提交（`dev-ui`）**：`c0a1a5bb67d7b6565e092874da2a6906b2cc17c3`
- **代码与测试提交 SHA**：`7b8930eac01b3c7bd240317d576017721c9664f2`
  - 变更范围（13 个文件）：
    - 外壳视口锁定：`pnkx-ui/src/mobile/router/index.js`、`pnkx-ui/src/mobile/layout/index.vue`、`pnkx-ui/src/mobile/styles/mobile.scss`
    - 统一图标解析与渲染：`pnkx-ui/src/mobile/utils/vantIcons.js`、`pnkx-ui/src/mobile/utils/iconResolver.js`、`pnkx-ui/src/mobile/utils/icon.js`、`pnkx-ui/src/mobile/components/MobileDataIcon.vue`
    - 记一笔与键盘无滚动重设计：`pnkx-ui/src/mobile/views/bookkeeping/record-add.vue`、`pnkx-ui/src/mobile/views/bookkeeping/components/Calculator.vue`
    - 业务图标数据化接入：`pnkx-ui/src/mobile/views/bookkeeping/components/RecordCard.vue`、`pnkx-ui/src/mobile/views/function/index.vue`
    - 自动化测试与验收：`pnkx-ui/tests/unit/mobile-icon-resolver.test.mjs`、`pnkx-ui/scripts/verify-quick-entry-icons-acs.mjs`
- **自测报告独立提交**：本文件单独提交于 `7b8930eac01b3c7bd240317d576017721c9664f2` 之上（最终 SHA 见 `git log -n 2` 与交接摘要）。

---

## 2. 逐项验收结果（AC-01 ~ AC-05，共 34/34 PASS）

脚本：`pnkx-ui/scripts/verify-quick-entry-icons-acs.mjs`  
完整日志：`/Users/peihaoyu/.gemini/antigravity-cli/brain/3a64867d-28f2-4db2-a58c-fe725690daa3/scratch/quick-entry-icons-evidence/logs/verify-ac01-05.log`

| 验收项 | 检查维度 | 结果 | 关键观测数据 |
| --- | --- | --- | --- |
| **AC-01** | `390×844` 亮/暗 × 支出/收入/转账（6 项） | **PASS (6/6)** | `docDiff=0`, `formDiff=0`, `scrollY=0`, `remarkB=330(转账266) <= keypadT=623`, `keypad pos=static`, `frameW=390`, `smallTouch=0` |
| **AC-01** | `768×900` (`pnkx-force-mode='mobile'`) 亮/暗 × 支出/收入/转账（6 项） | **PASS (6/6)** | `docDiff=0`, `formDiff=0`, `scrollY=0`, `remarkB=330(转账266) <= keypadT=679`, `frameW=560`（居中于 680px 壳内）, `smallTouch=0` |
| **AC-01** | `390×667` + 安全区模拟（top 20px / bottom 34px）亮/暗 × 支出/收入/转账（6 项） | **PASS (6/6)** | 自动切换紧凑档（间距 4px、键高 44px），`docDiff=0`, `formDiff=0`, `scrollY=0`, `remarkB=314(转账254) <= keypadT=462`, `smallTouch=0` |
| **AC-02** | 一级分类四列固定布局与后方分类替换第 3 格 | **PASS** | 初始 `["餐饮美食","交通出行","居家物业","全部分类"]`；从全部分类第 2 页选「教育学习」后变为 `["餐饮美食","交通出行","教育学习","全部分类"]`，前两格稳定 |
| **AC-02** | 分类分页、返回一级保留所在页与取消恢复原选择 | **PASS** | 页码 `第 1 / 2 页 -> 第 2 / 2 页 -> 进入二级 -> 返回一级保持第 2 / 2 页`；点击有子项分类后取消恢复原选择「教育学习」；长二级列表分页选中末项「聚餐」 |
| **AC-02** | 长账户名无障碍名称与分页选择 | **PASS** | `title`/`aria-label` 保留完整账户名「中国工商银行工资储蓄超级长名称账户尾号8866」，账户弹层翻页可选末项「邮政储蓄卡」 |
| **AC-02** | 备注/AI 键盘互斥、取消保原值、算式与焦点恢复 | **PASS** | 打开备注层时 `.calc` `aria-disabled="true"`；取消后备注保持「填备注」且焦点回到 `[data-test="remark-trigger"]`；完成后首行摘要显示「第一行摘要备注」，算式 `12+3` 完整保留且键盘恢复可用 |
| **AC-02** | 多附件入口固定行高与预览逐张切换 | **PASS** | 上传 2 张图片后入口文本更新为 `附件 2`，按钮高度维持 `44px -> 44px` 不撑高表单；预览层支持 `2 / 2 -> 1 / 2` 切换与删除 |
| **AC-02** | 转账双账户校验与 `type=0` 提交 | **PASS** | 同账户点击确定触发「转出账户与转入账户不能相同」拦截；改选不同账户后提交 `POST /bookkeeping/record` 载荷含 `type: 0, typeDifference: "2", account: 71, otherAccount: 72` |
| **AC-03** | 加载态骨架暂停提交与失败原地重试 | **PASS** | 分类慢响应时展示等高 56px 骨架且确认键 `disabled`；500 失败出现行内错误与「重试」按钮，点击重试恢复 4 列宫格 |
| **AC-03** | 空态提示、纪念日不关联与键盘可用 | **PASS** | 空分类提示「暂无可用分类」、空账户提示「暂无可用账户」、空纪念日仍可选「不关联纪念日」，备注与数字键盘正常输入 |
| **AC-03** | 403 无权限态提示与受限提交停用 | **PASS** | 403 响应在分类区显示无权限告警并禁用提交键 |
| **AC-03** | 编辑模式删除二次确认、AI 失败留原文、保存失败留草稿重试 | **PASS** | `?recordId=701` 右侧删除键触发二次确认（取消安全）；AI 解析 500 保留原输入文本「咖啡35元保留原文」；`PUT` 首次 500 失败后保留金额/分类/账户/备注/附件草稿，二次点击提交成功 |
| **AC-03** | 类型快速切换竞态保护 | **PASS** | 支出慢响应（600ms）未返回前快速切换收入（40ms），最终页面仅展示收入分类 `["工资收入","理财收益","人情红包","全部分类"]`，慢旧响应被请求序号丢弃（同时修复了初始化期间 `isInitializing` 吞掉用户切 Tab 的真实竞态缺陷） |
| **AC-04** | 记账分类与 RecordCard 图标数据化 | **PASS** | 覆盖移动端 SVG 资产（`c-zaowuwancan`/`c-gongzi`/`c-zhuanzhang`）、PC SVG sprite（`c-交通`）、已安装 Vant（`gift-o`/`clock-o`）、安全图片 URL（`/profile/upload/coffee.svg?v=2` 自动补全 API 前缀）、二级空/坏图继承一级、合成「最近使用」`clock-o` + 子项真实/继承图标、旧键 `c-can` 回退 `bill-o`、标准转账默认 `c-zhuanzhang`、旧转账带 `typeObject.typeIcon` 优先渲染、换值自动重置失败态 |
| **AC-05** | `/m/function` 生活助手与情侣空间图标数据化 | **PASS** | 普通组与情侣空间统一走 `MobileDataIcon`；有效数据库图标（资产/PC sprite/Vant/图片 URL）完全优先于旧 emoji（宫格零 emoji）；空值/`#`/加载失败回退 `apps-o`；更换图标后刷新即变并更新 `bolgMenu` 缓存；点击「情侣卡券」正常跳转 `/m/card` |

---

## 3. 全量门禁与既有回归结果

| 门禁项 | 命令 | 结果 | 日志路径 |
| --- | --- | --- | --- |
| 单元测试（含 `mobile-icon-resolver.test.mjs`） | `npm run test:unit` | **PASS (100/100, 0 fail)** | `.../logs/unit.log` |
| 生产构建 | `npm run build` | **PASS (exit 0, 592 precache entries)** | `.../logs/build.log` |
| 轻量工作台校验 | `npm run validate:ui` | **PASS** | `.../logs/validate-ui.log` |
| 移动路由映射检查 | `npm run check:mobile-map` | **PASS (71 路由 / 70 映射)** | `.../logs/mobile-map.log` |
| ESLint 校验 | `npm run lint` | **PASS (0 errors, 218 pre-existing warnings)** | `.../logs/lint.log` |
| 既有 Playwright 回归 | `playwright test tests/e2e/03-bookkeeping.spec.mjs tests/e2e/12-interaction-batch1.spec.mjs` | **PASS (20/20 passed, 0 failed)** | `.../logs/e2e-regression.log` |

所有日志根目录：`/Users/peihaoyu/.gemini/antigravity-cli/brain/3a64867d-28f2-4db2-a58c-fe725690daa3/scratch/quick-entry-icons-evidence/logs/`

---

## 4. 旧图标键核查与联调说明

核查仓库 `pnkx-ui/src/mobile/assets/svg/`（移动端业务 SVG）、`pnkx-ui/src/assets/icons/svg/`（PC `vite-plugin-svg-icons` sprite 注册表）、`vant@4.10.2` 真实图标集（259 个，由 `vantIcons.js` 与单元测试锁死校验）、`pnkx-ui/tests/mock-server/fixtures/` 及 `pnkx-admin` 迁移脚本与控制器代码：

1. **已打包可直接命中的键**：
   - 移动端业务 SVG（`src/mobile/assets/svg/*.svg`，优先级 1a）：`c-zaowuwancan`、`c-shipinjiushui`、`c-jiaotong`、`c-chuzuche`、`c-gongjiaoche`、`c-jijiawuye`、`c-shuidian`、`c-kuandai`、`c-yifushipin`、`c-baobao`、`c-yiliao`、`c-xuexi`、`c-gongzi`、`c-gongzishouru`、`c-jiangjin`、`c-touzi`、`c-jinrong`、`c-hongbao`、`c-zhuanzhang`、`jizhang`、`daiban`、`kaquan`、`jinianri`、`yimazhushou`、`money`、`shopping`、`star`、`link`、`lock`、`message`、`peoples`、`tool`、`chart`、`component`、`documentation`、`drag`、`education`、`guide` 等。
   - PC SVG sprite（`src/assets/icons/svg/*.svg`，优先级 1b）：中文分类与菜单键如 `c-早午晚餐`、`c-交通`、`c-工资`、`c-转账`、`c-衣服饰品`、`纪念日`、`姨妈助手`、`优惠券` 等；经 `virtual:svg-icons-names` 注册校验后直接走 `<svg><use href="#icon-..." /></svg>` 渲染。
   - 已安装 Vant 4.10.2 图标名（优先级 2）：`gift-o`、`apps-o`、`bill-o`、`clock-o`、`exchange`、`shield-o`、`flower-o`、`gold-coin-o`、`calendar-o`、`bulb-o`、`notes-o` 等 259 个已校验图标。
2. **未打包 / 触发安全回退的旧键**：
   - `c-can`、`c-gouwu`：仅出现在旧版 mock fixtures（`tests/mock-server/fixtures/bookkeeping.json` 与 `home.json`）及文档示例中，**在移动端 SVG 与 PC SVG sprite 中均不存在**，当前按设计规范自动回退至 `bill-o`，杜绝破图或空白字形。
   - `PxBookkeepingClassificationController.getClassificationList` 后端合成的「最近使用」分组（`id=null, typeName="最近使用", typeIcon="最近"`）：`最近` 未登记为图标键，移动端按规范识别合成「最近使用」分组并固定使用 `clock-o` 图标，其子项继续按真实 `typeIcon`（缺失继承所属真实一级图标）渲染。
   - SQL 迁移脚本中部分历史 `sys_menu.icon` 值如 `#`、`calendar`、`image`、`share`、`first-aid-kit`、`miniprogram`：其中 `#` 按无效占位回退 `apps-o`；未命中本地 SVG/sprite/Vant 的键（如 `first-aid-kit`、`miniprogram`、`calendar`、`image`、`share`）同样安全回退至 `apps-o`（不渲染空白字形或旧 emoji）。
3. **联调建议**：
   - 后端真实库 `px_bookkeeping_classification.type_icon` 若沿用 PC 端的中文键（如 `c-早午晚餐`、`c-交通`）或拼音键（如 `c-zaowuwancan`、`c-jiaotong`）、Vant 名或 `/profile/upload/...` 上传图路径，移动端均可开箱直出；若历史数据仍存 `c-can`/`c-gouwu`，建议在后台分类管理中改为已打包键（如 `c-zaowuwancan`、`c-yifushipin`）或上传自定义图标。
   - `sys_menu.icon`（`is_app='1'`）若为 `first-aid-kit`/`calendar`/`miniprogram` 等 Element/旧图标名，建议按需在菜单管理更新为已打包业务键、有效 Vant 名称（如 `shield-o`、`calendar-o`）或上传图 URL，修改后移动端刷新 `/m/function` 即可立即生效。

---

## 5. 前后对照截图清单与目检结论

证据根目录：`/Users/peihaoyu/.gemini/antigravity-cli/brain/3a64867d-28f2-4db2-a58c-fe725690daa3/scratch/quick-entry-icons-evidence/`

- **改前基线（`c0a1a5bb`）目录**：`before/`（32 张）
- **改后成品（`7b8930ea`）目录**：`after/`（34 张，含新增 `add-remark-sheet-390x844-{light,dark}.png`）
- **覆盖矩阵**：
  - `/m/bookkeeping/record/add`：`add-{expense,income,transfer}-{390x844,390x667-safe,768x900}-{light,dark}.png`、`add-category-sheet-390x844-{light,dark}.png`、`add-remark-sheet-390x844-{light,dark}.png`
  - `/m/bookkeeping` 与 `/m/bookkeeping/record`：`bookkeeping-{390x844,768x900}-{light,dark}.png`、`bookkeeping-record-{390x844,768x900}-{light,dark}.png`
  - `/m/function`：`function-{390x844,768x900}-{light,dark}.png`

### 目检结论（已逐张读取核验）
1. **同屏无滚动与零遮挡**：改前 `390×667` 下分类宫格折行导致账户半截、纪念日与备注完全被键盘盖住；改后 `390×844`、`390×667`（含安全区）与 `768×900`（居中 560px）在支出/收入/转账下均零滚动条，备注与附件位于键盘上方且留白合理。
2. **暗色模式零白块与高对比**：改前一级分类使用固定浅色 hex 圆底（`#DDEAFF` 等）且确认键白字对比度不足、AI/退格图标暗色发黑；改后统一使用 Direction C `--pnkx-*` 语义令牌底板，确认键改用 `--pnkx-text-inverse`，打包的深色线条业务 SVG 在暗色模式下自动加柔和描边光晕，清晰可辨且外部数据库图片保持原色。
3. **弹层分页与图标数据化**：全部分类/二级分类分页栏固定可见，「最近使用」使用 `clock-o` 图标，备注层独立弹起并暂停数字键盘；`RecordCard` 与 `/m/function`（含情侣空间）全面由数据库图标驱动，彻底消除 `/m/function` 宫格旧 emoji 干扰。
