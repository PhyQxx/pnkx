/**
 * TD-07 跨端 API 契约测试（离线）：pnkx-uniapp/api/** 中声明的接口
 * 必须存在于后端 OpenAPI 快照 docs/api-contract/openapi.json（由
 * SWAGGER_ENABLED=true 的后端 /v3/api-docs 导出）。
 *
 * 快照落后于后端实际接口时：重新导出快照（见 docs/api-contract/README.md）；
 * 后端删除/改名接口导致此处失败时：说明移动端在用已下线接口，需同步修复。
 *
 * 运行：pnpm test:contracts（= node tests/api-contract.test.js，纯本地，无网络）
 */
const fs = require('fs')
const path = require('path')
const assert = require('assert')

const root = path.resolve(__dirname, '..')
const repo = path.resolve(root, '..')
const snapshotPath = path.join(repo, 'docs', 'api-contract', 'openapi.json')

function test(name, fn) {
  try {
    fn()
    console.log(`ok - ${name}`)
  } catch (error) {
    console.error(`not ok - ${name}`)
    console.error(error.message)
    process.exitCode = 1
  }
}

/** 递归收集 api/**\/ *.js（标准 request({url, method}) 形态） */
function listApiFiles(dir) {
  const out = []
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name)
    if (entry.isDirectory()) out.push(...listApiFiles(full))
    else if (entry.isFile() && entry.name.endsWith('.js') && entry.name !== 'model.js') out.push(full)
  }
  return out
}

/** 归一化路径：模板串/字符串拼接统一为 openapi 的 {param} 形式；忽略参数名差异 */
function normalizePath(url) {
  return url
    .replace(/\$\{[^}]+\}/g, '{param}')
    .replace(/\/$/, '/{param}')
    .replace(/\{[^}]*\}/g, '{}')
}

/** 从单个 api 文件提取 (url, method) 对：method 取同请求块内 url 之后最近的 method 声明，缺省 get */
function extractEndpoints(file, content) {
  const endpoints = []
  const urlPattern = /url:\s*['"`]([^'"`]+)['"`]/g
  let match
  while ((match = urlPattern.exec(content)) !== null) {
    const after = content.slice(match.index, match.index + 400)
    const methodMatch = after.match(/method:\s*['"]?([a-zA-Z]+)['"]?/)
    endpoints.push({
      file: path.relative(root, file),
      url: match[1],
      method: (methodMatch ? methodMatch[1] : 'get').toLowerCase()
    })
  }
  return endpoints
}

test('openapi 快照存在且可解析', () => {
  assert.ok(fs.existsSync(snapshotPath), '缺少 docs/api-contract/openapi.json，请按 README 重新导出')
  const doc = JSON.parse(fs.readFileSync(snapshotPath, 'utf8'))
  assert.ok(doc.openapi, '不是 OpenAPI 文档')
  assert.ok(doc.paths && Object.keys(doc.paths).length > 50, `paths 过少：${Object.keys(doc.paths).length}`)
})

test('核心接口（登录/记账/待办/提醒/AI 创意流）在快照中存在', () => {
  const doc = JSON.parse(fs.readFileSync(snapshotPath, 'utf8'))
  // 注：药箱当前没有 uniapp 端 API（仅 pnkx-ui 后台维护），如未来移动端接入需补充此处
  const core = [
    ['api/login.js', '/login', 'post'],
    ['api/login.js', '/getInfo', 'get'],
    // POST /logout 由 Spring Security LogoutFilter 处理（SecurityConfig logoutUrl），
    // 不是 Controller，天然不出现在 springdoc 快照中——移动端该调用仍然有效
    ['api/login.js', '/captchaImage', 'get'],
    ['api/login.js', '/wx/login', 'post'],
    ['api/login.js', '/wx/phoneLogin', 'post'],
    ['api/px/life/bookkeeping/record.js', '/bookkeeping/record/list', 'get'],
    ['api/px/life/bookkeeping/record.js', '/bookkeeping/record', 'post'],
    ['api/px/life/bookkeeping/record.js', '/bookkeeping/record', 'put'],
    ['api/px/life/bookkeeping/record.js', '/bookkeeping/record/export', 'get'],
    ['api/px/life/bookkeeping/record.js', '/bookkeeping/record/aiParse', 'post'],
    ['api/px/life/todo.js', '/admin/toDo/list', 'get'],
    ['api/px/life/todo.js', '/admin/toDo', 'post'],
    ['api/px/life/todo.js', '/admin/toDo', 'put'],
    ['api/px/life/todo.js', '/admin/toDo/export', 'get'],
    ['api/px/life/reminder.js', '/reminder/today', 'get'],
    ['api/px/life/reminder.js', '/reminder/notifications', 'get'],
    ['api/px/life/reminder.js', '/reminder/notifications/read', 'put'],
    ['pages_tools/api/aiCreative.js', '/ai/creative/stream', 'post']
  ]
  const missing = core.filter(([file, url, method]) => {
    const spec = doc.paths[url]
    return !spec || !spec[method]
  })
  assert.strictEqual(missing.length, 0,
    '快照缺失的移动端核心接口:\n' + missing.map(([f, u, m]) => `${f}: ${m.toUpperCase()} ${u}`).join('\n'))
})

test('api/** 全量扫描：声明的每个 (url, method) 都在快照中', () => {
  const doc = JSON.parse(fs.readFileSync(snapshotPath, 'utf8'))
  const apiDir = path.join(root, 'api')
  const all = listApiFiles(apiDir).flatMap((file) =>
    extractEndpoints(file, fs.readFileSync(file, 'utf8')))
  assert.ok(all.length >= 30, `提取到的接口过少（${all.length}），解析逻辑可能失效`)
  const missing = all.filter(({ url, method }) => {
    const pathKey = Object.keys(doc.paths).find(
      (p) => normalizePath(p) === normalizePath(url) && doc.paths[p][method])
    return !pathKey
  })
  // 已知漂移（TD-07 首次快照时发现，均为移动端调用后端已不存在/已迁移的接口，
  // 属历史遗留死代码；修复移动端调用前在此登记，防止新增失配被淹没）：
  //   /email/admin/*        → 后端实际为 /system/email/sendHtmlEmail；sendSimpleEmail 后端不存在
  //   /homepage/*           → 后端无 HomepageController，首页数据走 /open/getSpecifyBusinessData/*
  //   /pxWebSocket/*        → 后端仅 JSR-356 /websocket/{userId}，无 HTTP 触发端点
  //   /system/dict/type/refreshCache → 后端已移除该接口
  //   getNewestAppInfo（/open、/app 两个前缀）→ 后端版本检查现为 /open/checkUpdate
  const knownDead = new Set([
    'post:/email/admin/sendSimpleEmail',
    'post:/email/admin/sendHtmlEmail',
    'get:/homepage/selectMenstruationRecordList',
    'get:/homepage/getCommemorationDayList',
    'get:/pxWebSocket/sendAllWebSocket',
    'get:/pxWebSocket/sendOneWebSocket/{}',
    'delete:/system/dict/type/refreshCache',
    'get:/open/getNewestAppInfo',
    'get:/app/getNewestAppInfo'
  ])
  const unknown = missing.filter(({ url, method }) => !knownDead.has(`${method}:${normalizePath(url)}`))
  assert.strictEqual(unknown.length, 0,
    '移动端声明但快照中不存在的接口:\n' + unknown.map(({ file, url, method }) => `${file}: ${method.toUpperCase()} ${url}`).join('\n'))
})

test('AI 创意流端点在移动端源码中未被改名', () => {
  const content = fs.readFileSync(path.join(root, 'pages_tools/api/aiCreative.js'), 'utf8')
  assert.ok(content.includes("'/ai/creative/stream'"), 'AI 创意流端点路径被改动，请核对后端契约')
})
