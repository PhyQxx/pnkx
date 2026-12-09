import { createRequire } from 'node:module'
import fs from 'node:fs'

const require = createRequire(new URL('../package.json', import.meta.url))
const { chromium } = require('@playwright/test')

const BASE_URL = process.env.BASE_URL || 'http://127.0.0.1:47241'
const AVATAR = 'data:image/svg+xml,%3Csvg xmlns=%22http://www.w3.org/2000/svg%22 width=%2264%22 height=%2264%22%3E%3Crect width=%2264%22 height=%2264%22 rx=%2232%22 fill=%22%23DBEAFE%22/%3E%3C/svg%3E'

const DYNAMIC_ROUTES = [
    {
        path: '/system', name: 'System', component: 'Layout', redirect: 'noRedirect', alwaysShow: true,
        meta: { title: '系统管理', icon: 'system' },
        children: [
            { path: 'menu', name: 'Menu', component: 'system/menu/index', meta: { title: '菜单管理', noCache: true } },
            { path: 'dept', name: 'Dept', component: 'system/dept/index', meta: { title: '部门管理', noCache: true } },
            { path: 'post', name: 'Post', component: 'system/post/index', meta: { title: '岗位管理', noCache: true } },
            { path: 'dict', name: 'Dict', component: 'system/dict/index', meta: { title: '字典管理', noCache: true } },
            { path: 'config', name: 'Config', component: 'system/config/index', meta: { title: '参数设置', noCache: true } },
            { path: 'aiModel', name: 'AiModel', component: 'px/life/aiModel/index', meta: { title: 'AI模型配置', noCache: true } },
            { path: 'sso', name: 'SsoClient', component: 'system/sso/index', meta: { title: 'SSO应用管理', noCache: true } },
            { path: 'log/operlog', name: 'Operlog', component: 'monitor/operlog/index', meta: { title: '操作日志', noCache: true } },
            { path: 'log/ailog', name: 'AiLog', component: 'px/ai/log/index', meta: { title: 'AI操作日志', noCache: true } }
        ]
    },
    {
        path: '/tool', name: 'Tool', component: 'Layout', redirect: 'noRedirect', alwaysShow: true,
        meta: { title: '系统工具', icon: 'tool' },
        children: [
            { path: 'job', name: 'Job', component: 'monitor/job/index', meta: { title: '定时任务', noCache: true } },
            { path: 'swagger', name: 'Swagger', component: 'tool/swagger/index', meta: { title: '系统接口', noCache: true } }
        ]
    },
    {
        path: '/monitor', name: 'Monitor', component: 'Layout', redirect: 'noRedirect', alwaysShow: true,
        meta: { title: '系统监控', icon: 'monitor' },
        children: [
            { path: 'online', name: 'Online', component: 'monitor/online/index', meta: { title: '在线用户', noCache: true } },
            { path: 'server', name: 'Server', component: 'monitor/server/index', meta: { title: '服务监控', noCache: true } },
            { path: 'cache', name: 'Cache', component: 'monitor/cache/index', meta: { title: '缓存监控', noCache: true } },
            { path: 'druid', name: 'Druid', component: 'monitor/druid/index', meta: { title: '数据监控', noCache: true } }
        ]
    },
    {
        path: '/mytool', name: 'Mytool', component: 'Layout', redirect: 'noRedirect', alwaysShow: true,
        meta: { title: '生活助手', icon: 'component' },
        children: [
            { path: 'toolUseLog/stats', name: 'ToolUseStats', component: 'px/life/toolUseLog/stats', meta: { title: '工具使用统计', noCache: true } }
        ]
    }
]

function parseRgb(str) {
    const m = String(str || '').match(/rgba?\(\s*(\d+)\s*,\s*(\d+)\s*,\s*(\d+)/)
    if (!m) return null
    return [Number(m[1]), Number(m[2]), Number(m[3])]
}

function relLum([r, g, b]) {
    const lin = v => {
        const s = v / 255
        return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4)
    }
    return 0.2126 * lin(r) + 0.7152 * lin(g) + 0.0722 * lin(b)
}

function contrastRatio(rgb1, rgb2) {
    const l1 = relLum(rgb1)
    const l2 = relLum(rgb2)
    return (Math.max(l1, l2) + 0.05) / (Math.min(l1, l2) + 0.05)
}

const results = []
function record(name, pass, detail) {
    results.push({ name, pass, detail })
    console.log(`[${pass ? 'PASS' : 'FAIL'}] ${name} — ${detail}`)
}

async function createMockContext(browser, { width = 1440, height = 900, dark = true, forceMode = null, failEmbed = false, slowWebview = false } = {}) {
    const mutations = []
    const context = await browser.newContext({
        viewport: { width, height },
        deviceScaleFactor: 1,
        timezoneId: 'Asia/Shanghai',
        serviceWorkers: 'block'
    })
    await context.addInitScript(({ dark, forceMode }) => {
        if (sessionStorage.getItem('ac-b4-init')) return
        sessionStorage.setItem('ac-b4-init', '1')
        localStorage.setItem('Admin-Token', 'ac-b4-token')
        localStorage.setItem('App-Theme', dark ? 'dark' : 'light')
        if (forceMode) localStorage.setItem('pnkx-force-mode', forceMode)
        else localStorage.removeItem('pnkx-force-mode')
    }, { dark, forceMode })

    await context.routeWebSocket(/.*/, ws => ws.close())
    await context.route('**/*', async route => {
        const req = route.request()
        const url = new URL(req.url())
        if (url.origin !== BASE_URL) return route.abort()

        if (url.pathname === '/mock-slow-embed') {
            if (slowWebview) {
                await new Promise(r => setTimeout(r, 3500))
            }
            return route.fulfill({ status: 200, contentType: 'text/html', body: '<!doctype html><html><body>Slow Page</body></html>' })
        }
        if (url.pathname.endsWith('/swagger-ui.html') || url.pathname.endsWith('/druid/index.html')) {
            if (failEmbed) return route.abort('failed')
            return route.fulfill({ status: 200, contentType: 'text/html', body: '<!doctype html><html><body>OK Embed</body></html>' })
        }

        let ep = null
        if (url.pathname.startsWith('/dev-api/')) ep = url.pathname.slice('/dev-api'.length)
        else if (url.pathname.startsWith('/prod-api/')) ep = url.pathname.slice('/prod-api'.length)
        if (!ep) return route.continue()

        const respond = body => route.fulfill({ status: 200, json: Array.isArray(body) ? body : { code: 200, ...body } })

        if (req.method() !== 'GET') {
            mutations.push(`${req.method()} ${ep}`)
            return respond({ msg: 'ok', data: true })
        }

        if (ep === '/getInfo') return respond({ roles: ['admin'], permissions: ['*:*:*'], user: { userId: 1, userName: 'linzhou', nickName: '林舟', avatar: AVATAR } })
        if (ep === '/getRouters') return respond({ data: DYNAMIC_ROUTES })
        if (ep === '/system/user/profile') return respond({ data: { userId: 1, userName: 'linzhou', nickName: '林舟', phonenumber: '13812345678', email: 'linzhou@pnkx.top', sex: '0', avatar: AVATAR, createTime: '2025-06-15 10:00:00' }, roleGroup: '超级管理员', postGroup: '研发负责人' })
        if (ep === '/system/notice/getUnreadNoticeList') return respond([])
        if (ep.startsWith('/system/dict/data/type/')) return respond({ data: [{ dictLabel: '正常', dictValue: '0' }, { dictLabel: '停用', dictValue: '1' }] })

        if (ep === '/system/config/list') return respond({ rows: [
            { configId: 1, configName: '默认主题', configKey: 'sys.index.skinName', configValue: 'direction-c', configType: 'Y', createTime: '2026-01-01 00:00:00' },
            { configId: 2, configName: '对象存储密钥', configKey: 'sys.oss.secretKey', configValue: 'sk-live-9876543210abcdef1234', configType: 'N', createTime: '2026-06-01 12:00:00' }
        ], total: 2 })
        if (ep === '/system/dict/type/list') return respond({ rows: [{ dictId: 1, dictName: '系统开关', dictType: 'sys_normal_disable', status: '0', createTime: '2026-01-01 00:00:00' }], total: 1 })
        if (ep === '/system/sso/list') return respond({ data: [{ id: 1, clientId: 'pnkx-blog', clientName: 'PNKX 博客', publicClient: false, redirectUris: ['https://pnkx.top/cb'], accessTokenMinutes: 30, refreshTokenMinutes: 1440 }] })
        if (ep === '/aiModel/list') return respond({ rows: [{ id: 1, modelName: 'GPT-4o-mini', modelKey: 'gpt-4o-mini', baseUrl: 'https://api.openai.com', apiKey: 'sk-proj-1234567890abcdefghij', isDefault: '1', isEnabled: '1', sort: 0 }], total: 1 })
        if (ep === '/system/menu/list') return respond({ data: [
            { menuId: 1, parentId: 0, menuName: '系统管理', icon: 'system', orderNum: 1, perms: '', component: '', menuType: 'M', status: '0', createTime: '2026-01-01 00:00:00' },
            { menuId: 2, parentId: 1, menuName: '用户管理', icon: 'user', orderNum: 1, perms: 'system:user:list', component: 'system/user/index', menuType: 'C', status: '0', createTime: '2026-01-01 00:00:00' }
        ] })
        if (ep === '/system/dept/list') return respond({ data: [{ deptId: 100, parentId: 0, deptName: 'Pei你看雪', orderNum: 0, status: '0', createTime: '2026-01-01 00:00:00' }, { deptId: 101, parentId: 100, deptName: '研发中心', orderNum: 1, status: '0', createTime: '2026-02-01 00:00:00' }] })
        if (ep === '/system/post/list') return respond({ rows: [{ postId: 1, postCode: 'se', postName: '全栈工程师', postSort: 1, status: '0', createTime: '2026-01-01 00:00:00' }], total: 1 })
        if (ep === '/monitor/online/list') return respond({ rows: [{ tokenId: 'tok-1', userName: 'linzhou', deptName: '研发中心', ipaddr: '114.242.10.21', loginLocation: '北京市', browser: 'Chrome', os: 'macOS', loginTime: Date.now() }], total: 1 })
        if (ep === '/monitor/job/list') return respond({ rows: [{ jobId: 1, jobName: '每日数据库备份', jobGroup: 'SYSTEM', invokeTarget: 'backupTask.run()', cronExpression: '0 0 3 * * ?', status: '0' }], total: 1 })
        if (ep === '/monitor/operlog/list') return respond({ rows: [{ operId: 501, title: '参数设置', businessType: 2, requestMethod: 'PUT', operName: 'linzhou', operIp: '114.242.10.21', operLocation: '北京市', operParam: '{"key":"a"}', jsonResult: '{"code":200}', status: 0, operTime: '2026-12-08 01:20:00' }], total: 1 })
        if (ep === '/ai/log/list') return respond({ rows: [{ id: 1, question: '记录午餐 38 元', intent: 'bookkeeping', confidence: 0.96, modelKey: 'gpt-4o-mini', durationMs: 820, writeStatus: 'confirmed', createTime: '2026-12-08 01:00:00' }], total: 1 })
        if (ep === '/ai/log/statistics') return respond({ data: { totalCalls: 128, avgConfidence: 0.94, avgDuration: 790, intentDistribution: [{ name: 'bookkeeping', value: 60 }], dailyCounts: [{ date: '12-07', count: 24 }] } })
        if (ep === '/monitor/server') return respond({ data: {
            cpu: { cpuNum: 8, sys: 12.4, used: 26.8, free: 60.5 },
            mem: { total: 16, used: 13.4, free: 2.6, usage: 83.75 },
            jvm: { total: 1024, used: 612, free: 412, usage: 59.77, name: 'OpenJDK', version: '21', startTime: '2026-12-01', runTime: '7d', home: '/usr/lib/jvm' },
            sys: { computerName: 'pnkx-01', computerIp: '10.0.1.12', osName: 'Linux', osArch: 'amd64', userDir: '/opt/pnkx' },
            sysFiles: [{ dirName: '/', sysTypeName: 'ext4', typeName: '系统盘', total: '100G', free: '14G', used: '86G', usage: 86 }]
        } })
        if (ep === '/monitor/cache') return respond({ data: {
            info: { redis_version: '7.2.4', redis_mode: 'standalone', tcp_port: '6379', connected_clients: '12', uptime_in_days: '42', used_memory_human: '128M', used_cpu_user_children: '18.2', maxmemory_human: '1G', aof_enabled: '1', rdb_last_bgsave_status: 'ok', instantaneous_input_kbps: '12', instantaneous_output_kbps: '24' },
            dbSize: 1842,
            commandStats: [{ name: 'get', value: '14000' }, { name: 'set', value: '3200' }]
        } })
        if (ep === '/tools/use/log/stats') return respond({ data: [{ toolId: 'img', toolName: '图片压缩', useCount: 142, lastUsedTime: '2026-12-08 02:00:00' }] })
        if (ep === '/tools/use/log/list') return respond({ rows: [{ id: 1, toolId: 'img', toolName: '图片压缩', source: 'mp', ip: '114.242.10.21', createTime: '2026-12-08 02:00:00' }], total: 1 })
        if (ep === '/system/dataGroup/list') return respond({ rows: [{ id: 1, groupName: '林舟 & 顾宁的家', spaceType: 'couple', ownerUserId: 1, visibilityJson: '["todo","shopping"]' }], total: 1 })

        return respond({ data: [], rows: [], total: 0 })
    })

    const page = await context.newPage()
    return { context, page, mutations }
}

const browser = await chromium.launch()

try {
    // --- AC-B4-01: Sensitive masking & High-risk confirmations ---
    {
        const { context, page, mutations } = await createMockContext(browser, { width: 1440, dark: true })
        await page.goto(`${BASE_URL}/system/config`, { waitUntil: 'networkidle' })
        await page.waitForTimeout(400)
        const maskedText = await page.locator('.config-value-text.is-masked').first().textContent()
        const rawVisibleBefore = (await page.content()).includes('sk-live-9876543210abcdef1234')
        await page.locator('.config-reveal-btn').first().click()
        await page.waitForTimeout(150)
        const revealedText = await page.locator('.config-value-text').nth(1).textContent()
        record('AC-B4-01 Config sensitive masking & toggle', Boolean(maskedText?.includes('••••••') && !rawVisibleBefore && revealedText?.includes('sk-live-9876543210abcdef1234')), `masked=${maskedText?.trim()}, revealed=${revealedText?.trim()}`)

        // Clear cache confirm + cancel
        await page.getByRole('button', { name: '清理缓存' }).first().click()
        await page.waitForTimeout(200)
        const dialogVisible = await page.locator('.el-message-box').isVisible()
        await page.locator('.el-message-box__btns button').first().click() // Cancel
        await page.waitForTimeout(200)
        record('AC-B4-01 Config clearCache secondary confirm (cancel safe)', dialogVisible && mutations.length === 0, `dialog=${dialogVisible}, mutations=${mutations.length}`)
        await context.close()
    }

    {
        const { context, page } = await createMockContext(browser, { width: 1440, dark: true })
        await page.goto(`${BASE_URL}/system/sso`, { waitUntil: 'networkidle' })
        await page.waitForTimeout(300)
        const ssoMasked = await page.locator('.secret-masked').first().textContent()
        record('AC-B4-01 SSO Client Secret masked', Boolean(ssoMasked && ssoMasked.includes('脱敏')), `text=${ssoMasked?.trim()}`)

        await page.goto(`${BASE_URL}/system/aiModel`, { waitUntil: 'networkidle' })
        await page.waitForTimeout(300)
        const aiSecret = await page.locator('.card-secret__val').first().textContent()
        const aiRawExposed = (await page.content()).includes('sk-proj-1234567890abcdefghij')
        record('AC-B4-01 AiModel API Key masked', Boolean(aiSecret?.includes('••••••') && !aiRawExposed), `masked=${aiSecret?.trim()}`)
        await context.close()
    }

    {
        const { context, page, mutations } = await createMockContext(browser, { width: 1440, dark: true })
        // Online force logout confirm
        await page.goto(`${BASE_URL}/monitor/online`, { waitUntil: 'networkidle' })
        await page.waitForTimeout(300)
        await page.getByRole('button', { name: '强退' }).first().click()
        await page.waitForTimeout(200)
        const onlineMsg = await page.locator('.el-message-box__message').textContent()
        await page.locator('.el-message-box__btns button').first().click()
        await page.waitForTimeout(150)
        record('AC-B4-01 Online forceLogout current-user high-risk confirm', Boolean(onlineMsg?.includes('高危警告') && mutations.length === 0), `msg=${onlineMsg?.trim().slice(0, 36)}`)

        // Job immediate run confirm
        await page.goto(`${BASE_URL}/tool/job`, { waitUntil: 'networkidle' })
        await page.waitForTimeout(300)
        await page.getByRole('button', { name: '执行一次' }).first().click()
        await page.waitForTimeout(200)
        const jobMsg = await page.locator('.el-message-box__message').textContent()
        await page.locator('.el-message-box__btns button').first().click()
        await page.waitForTimeout(150)
        record('AC-B4-01 Job immediate run high-risk confirm', Boolean(jobMsg?.includes('高危操作') && mutations.length === 0), `msg=${jobMsg?.trim().slice(0, 36)}`)

        // Cache clear confirm
        await page.goto(`${BASE_URL}/monitor/cache`, { waitUntil: 'networkidle' })
        await page.waitForTimeout(400)
        await page.getByRole('button', { name: '清空参数缓存' }).click()
        await page.waitForTimeout(200)
        const cacheMsg = await page.locator('.el-message-box__message').textContent()
        await page.locator('.el-message-box__btns button').first().click()
        await page.waitForTimeout(150)
        const canvasCount = await page.locator('.chart-box canvas').count()
        record('AC-B4-01 Cache clear confirm + ECharts rendered', Boolean(cacheMsg?.includes('高危操作') && mutations.length === 0 && canvasCount === 2), `canvases=${canvasCount}, mutations=${mutations.length}`)
        await context.close()
    }

    // --- AC-B4-01: Focus de-hardcode (toolUseLog/stats & ai/log) & Server >80% danger ---
    {
        const statsSrc = fs.readFileSync(new URL('../src/views/px/life/toolUseLog/stats.vue', import.meta.url), 'utf8')
        const statsHex = (statsSrc.match(/#[0-9a-fA-F]{3,8}\b/g) || []).length
        const aiLogSrc = fs.readFileSync(new URL('../src/views/px/ai/log/index.vue', import.meta.url), 'utf8')
        const aiLogHex = (aiLogSrc.match(/#[0-9a-fA-F]{3,8}\b/g) || []).length
        record('AC-B4-01 Zero hardcoded hex in toolUseLog/stats & ai/log', statsHex === 0 && aiLogHex === 0, `statsHex=${statsHex}, aiLogHex=${aiLogHex}`)

        const { context, page } = await createMockContext(browser, { width: 1440, dark: true })
        await page.goto(`${BASE_URL}/mytool/toolUseLog/stats`, { waitUntil: 'networkidle' })
        await page.waitForTimeout(300)
        const bgRgb = await page.evaluate(() => getComputedStyle(document.querySelector('.tool-use-stats')).backgroundColor)
        const lum = relLum(parseRgb(bgRgb) || [255, 255, 255])
        record('AC-B4-01 toolUseLog/stats dark surface lum', lum < 0.05, `bg=${bgRgb}, lum=${lum.toFixed(4)}`)

        await page.goto(`${BASE_URL}/monitor/server`, { waitUntil: 'networkidle' })
        await page.waitForTimeout(300)
        const serverCheck = await page.evaluate(() => {
            const kpis = document.querySelectorAll('.kpi-card').length
            const dangerEl = document.querySelector('.text-danger')
            const color = dangerEl ? getComputedStyle(dangerEl).color : ''
            return { kpis, color }
        })
        const dangerRgb = parseRgb(serverCheck.color)
        const isReddish = Boolean(dangerRgb && dangerRgb[0] > 180 && dangerRgb[0] > dangerRgb[2] + 40)
        record('AC-B4-01 Server monitor 4 KPI cards & >80% red alert', serverCheck.kpis === 4 && isReddish, `kpis=${serverCheck.kpis}, dangerColor=${serverCheck.color}`)
        await context.close()
    }

    // --- AC-B4-01: 768px P1 tables colgroup fill & zero clipping ---
    for (const p of ['/system/config', '/system/menu', '/system/dept', '/system/post', '/system/log/operlog', '/monitor/online', '/tool/job', '/mytool/toolUseLog/stats']) {
        const { context, page } = await createMockContext(browser, { width: 768, height: 900, dark: true })
        await page.goto(`${BASE_URL}${p}`, { waitUntil: 'networkidle' })
        await page.waitForTimeout(450)
        const metrics = await page.evaluate(() => {
            const tbl = document.querySelector('.el-table')
            const hdr = tbl ? tbl.querySelector('.el-table__header') : null
            const ratio = (tbl && hdr && tbl.clientWidth) ? hdr.scrollWidth / tbl.clientWidth : 0
            const overflow = document.documentElement.scrollWidth - window.innerWidth
            return { ratio: Number(ratio.toFixed(3)), overflow }
        })
        record(`AC-B4-01 768px table layout ${p}`, metrics.ratio >= 0.95 && metrics.ratio <= 1.05 && metrics.overflow <= 2, `ratio=${metrics.ratio}, overflow=${metrics.overflow}px`)
        await context.close()
    }

    // --- AC-B4-02: Swagger & Druid outer shell + unreachable error fallback ---
    for (const item of [
        { path: '/tool/swagger', expectedSrc: '/swagger-ui.html', label: 'Swagger' },
        { path: '/monitor/druid', expectedSrc: '/druid/index.html', label: 'Druid' }
    ]) {
        const { context, page } = await createMockContext(browser, { width: 1440, dark: true })
        await page.goto(`${BASE_URL}${item.path}`, { waitUntil: 'networkidle' })
        await page.waitForTimeout(400)
        const okCheck = await page.evaluate(exp => {
            const iframe = document.querySelector('iframe.pnkx-embed-iframe')
            const src = iframe ? iframe.getAttribute('src') : ''
            const hasNewWin = Array.from(document.querySelectorAll('button')).some(b => b.textContent.includes('新窗口打开'))
            const hasBadge = document.body.textContent.includes('外部嵌入')
            return { srcOk: Boolean(src && src.includes(exp)), hasNewWin, hasBadge }
        }, item.expectedSrc)
        record(`AC-B4-02 ${item.label} unified shell & untouched iframe`, okCheck.srcOk && okCheck.hasNewWin && okCheck.hasBadge, JSON.stringify(okCheck))
        await context.close()

        // Unreachable / error fallback test
        const errCtx = await createMockContext(browser, { width: 1440, dark: true, failEmbed: true })
        await errCtx.page.goto(`${BASE_URL}${item.path}`, { waitUntil: 'domcontentloaded' })
        await errCtx.page.waitForTimeout(1000)
        const triggerFallback = await errCtx.page.evaluate(() => {
            const iframe = document.querySelector('iframe.pnkx-embed-iframe')
            if (iframe) iframe.dispatchEvent(new Event('error'))
            return Boolean(iframe)
        })
        await errCtx.page.waitForTimeout(200)
        const errText = await errCtx.page.locator('.pnkx-embed-card--error').textContent().catch(() => '')
        record(`AC-B4-02 ${item.label} unreachable error fallback`, triggerFallback && errText.includes('不可达') && errText.includes('新窗口打开'), `hasErrCard=${Boolean(errText)}`)
        await errCtx.context.close()
    }

    // --- AC-B4-03: /m/mine/setting theme + mode switch & <768px PC-only fallback ---
    {
        const { context, page } = await createMockContext(browser, { width: 390, height: 844, dark: true })
        await page.goto(`${BASE_URL}/m/mine/setting`, { waitUntil: 'networkidle' })
        await page.waitForTimeout(300)
        const themeBefore = await page.evaluate(() => document.documentElement.dataset.theme)
        await page.locator('.van-switch').click()
        await page.waitForTimeout(200)
        const themeAfter = await page.evaluate(() => document.documentElement.dataset.theme)
        const modeBtns = await page.evaluate(() => {
            return Array.from(document.querySelectorAll('.mode-switcher__btn')).map(b => ({
                text: b.textContent.trim(),
                h: Math.round(b.getBoundingClientRect().height)
            }))
        })
        const hasAll3 = ['恢复自动', '强制移动版', '切换电脑版'].every(t => modeBtns.some(b => b.text === t && b.h >= 44))
        record('AC-B4-03 /m/mine/setting theme toggle & 3-way mode switch', themeBefore === 'dark' && themeAfter === 'light' && hasAll3, `theme=${themeBefore}->${themeAfter}, btns=${JSON.stringify(modeBtns)}`)

        // <768px PC-only route fallback to /m/home
        await page.goto(`${BASE_URL}/monitor/server`, { waitUntil: 'networkidle' })
        await page.waitForTimeout(400)
        const finalPath = new URL(page.url()).pathname
        record('AC-B4-03 <768px PC-only route falls back to /m/home', finalPath === '/m/home', `finalPath=${finalPath}`)
        await context.close()
    }

    // --- Item 44 Dark header guardrail: /m/mine & /m/mine/about ---
    for (const item of [
        { path: '/m/mine', cardSel: '.mine-header-card', titleSel: '.mine-header__title', label: '/m/mine' },
        { path: '/m/mine/about', cardSel: '.about-brand-card', titleSel: '.about-brand__name', label: '/m/mine/about' }
    ]) {
        const { context, page } = await createMockContext(browser, { width: 768, height: 900, dark: true, forceMode: 'mobile' })
        await page.goto(`${BASE_URL}${item.path}?force=mobile`, { waitUntil: 'networkidle' })
        await page.waitForTimeout(350)
        const info = await page.evaluate(({ cardSel, titleSel }) => {
            const card = document.querySelector(cardSel)
            const title = document.querySelector(titleSel)
            const cs = getComputedStyle(card)
            const ts = getComputedStyle(title)
            return {
                bgImage: cs.backgroundImage,
                bg: cs.backgroundColor,
                fg: ts.color,
                width: Math.round(card.getBoundingClientRect().width)
            }
        }, item)
        const ratio = contrastRatio(parseRgb(info.bg), parseRgb(info.fg))
        record(`AC-B4-03 ${item.label} dark header contrast & 768px <=680px`, info.bgImage === 'none' && ratio >= 4.5 && info.width <= 680, `bgImage=${info.bgImage}, contrast=${ratio.toFixed(2)}:1, width=${info.width}px`)
        await context.close()
    }

    // --- /m/webview full spec verification ---
    {
        // 1. Empty URL & invalid protocol
        const { context, page } = await createMockContext(browser, { width: 390, height: 844, dark: true })
        await page.goto(`${BASE_URL}/m/webview?title=空参数测试`, { waitUntil: 'networkidle' })
        await page.waitForTimeout(250)
        const emptyCheck = await page.evaluate(() => {
            const hasIframe = Boolean(document.querySelector('iframe'))
            const text = document.body.textContent
            const backBtn = document.querySelector('button[aria-label="返回上一页"]')
            const r = backBtn ? backBtn.getBoundingClientRect() : { width: 0, height: 0 }
            const card = document.querySelector('.webview-card')
            return {
                hasIframe,
                hasTitle: text.includes('无法打开该网页'),
                hasDesc: text.includes('缺少有效网页地址参数'),
                hasBtn: text.includes('返回上一页'),
                backAreaOk: r.width >= 44 && r.height >= 44,
                cardMaxWOk: card ? card.getBoundingClientRect().width <= 480 : false
            }
        })
        record('AC-B4-03 /m/webview empty URL state + aria-label >=44px', !emptyCheck.hasIframe && emptyCheck.hasTitle && emptyCheck.hasDesc && emptyCheck.hasBtn && emptyCheck.backAreaOk && emptyCheck.cardMaxWOk, JSON.stringify(emptyCheck))

        // Invalid protocol (javascript:)
        await page.goto(`${BASE_URL}/m/webview?url=javascript:alert(1)`, { waitUntil: 'networkidle' })
        await page.waitForTimeout(200)
        const jsIframeCount = await page.locator('iframe').count()
        record('AC-B4-03 /m/webview rejects non-http(s) protocol', jsIframeCount === 0, `iframeCount=${jsIframeCount}`)
        await context.close()

        // 2. Slow loading -> loading card + dark iframe surface -> timeout error card
        const slowCtx = await createMockContext(browser, { width: 390, height: 844, dark: true, slowWebview: true })
        await slowCtx.page.goto(`${BASE_URL}/m/webview?title=慢速页&url=${encodeURIComponent(BASE_URL + '/mock-slow-embed')}&timeout=1000`, { waitUntil: 'domcontentloaded' })
        await slowCtx.page.waitForTimeout(350)
        const loadingCheck = await slowCtx.page.evaluate(() => {
            const iframe = document.querySelector('.webview-iframe')
            const bg = iframe ? getComputedStyle(iframe).backgroundColor : ''
            const extBtn = document.querySelector('button[aria-label="在新窗口打开"]')
            const er = extBtn ? extBtn.getBoundingClientRect() : { width: 0, height: 0 }
            const text = document.body.textContent
            return {
                iframeBg: bg,
                extAreaOk: er.width >= 44 && er.height >= 44,
                hasLoadingText: text.includes('正在打开外部网页'),
                hasDirectBtn: text.includes('直接在新窗口打开')
            }
        })
        const iframeLum = relLum(parseRgb(loadingCheck.iframeBg) || [255, 255, 255])
        record('AC-B4-03 /m/webview loading card + dark surface anti-flash', iframeLum < 0.05 && loadingCheck.extAreaOk && loadingCheck.hasLoadingText && loadingCheck.hasDirectBtn, JSON.stringify(loadingCheck))

        // Wait past 1000ms timeout to verify timeout error fallback card
        await slowCtx.page.waitForTimeout(900)
        const timeoutCheck = await slowCtx.page.evaluate(() => {
            const text = document.body.textContent
            return {
                hasErrTitle: text.includes('页面加载失败或不支持站内打开'),
                hasErrDesc: text.includes('可重试加载，或在浏览器新窗口打开'),
                hasOpenBtn: text.includes('新窗口打开'),
                hasReloadBtn: text.includes('重新加载')
            }
        })
        record('AC-B4-03 /m/webview timeout/CSP fallback error card', timeoutCheck.hasErrTitle && timeoutCheck.hasErrDesc && timeoutCheck.hasOpenBtn && timeoutCheck.hasReloadBtn, JSON.stringify(timeoutCheck))
        await slowCtx.context.close()
    }

    // --- Mobile 10 routes zero horizontal overflow at 390 dark ---
    for (const mPath of ['/m/mine', '/m/mine/avatar', '/m/mine/info', '/m/mine/info/edit', '/m/mine/pwd', '/m/mine/setting/family', '/m/mine/help', '/m/mine/about', '/m/webview?title=测试', '/m/textview?title=协议&content=正文']) {
        const { context, page } = await createMockContext(browser, { width: 390, height: 844, dark: true })
        await page.goto(`${BASE_URL}${mPath}`, { waitUntil: 'networkidle' })
        await page.waitForTimeout(250)
        const overflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)
        record(`AC-B4-03 390px zero overflow ${mPath.split('?')[0]}`, overflow <= 1, `overflow=${overflow}px`)
        await context.close()
    }

    const passed = results.filter(r => r.pass).length
    console.log(`\nSummary: ${passed}/${results.length} PASS`)
    if (passed !== results.length) process.exitCode = 1
} finally {
    await browser.close()
}
