import assert from 'node:assert/strict'
import { createRequire } from 'node:module'
import { mkdir, mkdtemp, rm, writeFile } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import { join } from 'node:path'

const require = createRequire(new URL('../package.json', import.meta.url))
const { chromium, expect } = require('@playwright/test')

const baseUrl = process.env.WORKBENCH_URL || 'http://127.0.0.1:47231'
const browser = await chromium.launch()

const day = '2026-12-08'
const baseTodos = [
    { id: 101, content: '交房租', status: false, planEndTime: '2026-12-06 18:00:00', createTime: '2026-12-04 08:00:00', performer: '1', label: '生活,采购', remark: '留存回单' },
    { id: 102, content: '写周报', status: false, planEndTime: day + ' 17:00:00', createTime: '2026-12-06 08:00:00', remark: '本周复盘' },
    { id: 103, content: '预约年检', status: false, planEndTime: '2026-12-11 10:00:00', createTime: '2026-12-01 08:00:00' },
    { id: 104, content: '整理冬装', status: false, planEndTime: '2026-12-12 20:00:00', createTime: '2026-12-02 09:00:00' }
]
const baseMessages = [{ id: 301, nickName: '访客甲', content: '夹具留言', state: '0', createTime: day + ' 10:00:00' }]
const baseLinks = [{ id: 401, title: '友链申请 · 示例博客', status: '0', createTime: day + ' 09:30:00' }]
const baseNotice = { noticeId: 60, noticeTitle: '工作台使用提醒', noticeContent: '<p>夹具通知正文</p>', noticeType: '1', remark: '系统', createTime: day + ' 07:00:00' }
const baseBills = [
    [701, '午餐', '1', '25.50', '12:10', '日用账户'],
    [702, '工资', '0', '5000.00', '10:10', '储蓄账户'],
    [703, '转账', '2', '100.00', '09:10', '日用账户', '储蓄账户'],
    [704, '日用品', '1', '115.00', '08:10', '日用账户']
].map(([id, typeName, typeDifference, money, time, accountName, otherName]) => ({
    id, money, typeDifference, payTime: day + ' ' + time + ':00',
    typeObject: { typeName, typeDifference },
    accountObject: { accountName },
    otherAccountObject: otherName ? { accountName: otherName } : null
}))
const baseReminders = [
    { id: 50, title: '续费提醒', status: '0', sendTime: day + ' 09:15:00' },
    { id: 51, title: '服药提醒', status: '0', sendTime: day + ' 12:00:00' },
    { id: 52, title: '物业抄表', status: '0', sendTime: day + ' 13:00:00' },
    { id: 53, title: '家庭聚餐确认', status: '0', sendTime: day + ' 13:30:00' }
]
const baseItems = [
    { id: 39, listId: 10, name: '牛奶', quantity: 2 },
    { id: 40, listId: 10, name: '鸡蛋', quantity: 1 },
    { id: 41, listId: 10, name: '全麦吐司', quantity: 1 },
    { id: 42, listId: 10, name: '咖啡豆', quantity: 1 }
]

const modules = {
    todo: ['mytool', 'todo', '待办', 'px/life/todo/index'],
    bill: ['mytool', 'bookkeeping/record', '生活账本', 'px/life/bookkeeping/record'],
    calendar: ['mytool', 'familyCalendar', '家庭日历', 'px/life/calendar/index'],
    reminder: ['mytool', 'reminder', '提醒', 'px/life/reminder/index'],
    shopping: ['mytool', 'shopping', '购物清单', 'px/life/shopping/index'],
    diary: ['mytool', 'diary', '日记', 'px/life/diary/index'],
    lifeManager: ['mytool', 'lifeManager', '生活管家', 'px/life/lifeManager/index'],
    message: ['blog', 'message', '留言审核', 'px/blog/message/index'],
    friendlink: ['blog', 'friendlink', '友链审核', 'px/blog/friendlink/index'],
    article: ['blog', 'article', '文章', 'px/blog/article/index'],
    articleEdit: ['blog', 'articleedit', '新建文章', 'px/blog/article/edit/index', true],
    notice: ['notice', 'list', '通知', 'system/notice/index'],
    noticeDetail: ['notice', 'noticedetail', '通知详情', 'system/notice/details/index', true]
}

function buildRoutes(keys) {
    const groups = {}
    for (const key of keys) {
        const [group, path, title, component, hidden] = modules[key]
        groups[group] ||= {
            path: '/' + group, name: group, component: 'Layout',
            meta: { title: { mytool: '生活管理', blog: '内容管理', notice: '系统设置' }[group], icon: 'example' },
            redirect: 'noRedirect', alwaysShow: true, children: []
        }
        groups[group].children.push({
            path, name: 'Fixture-' + key, component, hidden,
            meta: { title, icon: 'edit', noCache: true }
        })
    }
    return Object.values(groups)
}

const pageOf = rows => ({ rows, total: rows.length })

async function scenario(options = {}) {
    const {
        width = 1440,
        height = 900,
        mode = 'admin',
        allowed = Object.keys(modules),
        center = true,
        preference = null,
        path = '/index',
        forcedMode = null,
        dark = false,
        hasTouch = width < 800,
        browserContext,
        initialOverrides = [],
        todos = baseTodos,
        bills = baseBills,
        reminders = baseReminders,
        shoppingItems = baseItems,
        calendarEvents = [
            { date: day, title: '写周报', sourceType: 'todo', sourceId: 102 },
            { date: '2026-12-10', title: '牙科复查', sourceType: 'todo', sourceId: 103 }
        ],
        unreadNotices = [],
        homeNotices = [baseNotice],
        actionCenterPayload = null
    } = options

    const context = browserContext || await browser.newContext({
        viewport: { width, height },
        deviceScaleFactor: 1,
        timezoneId: 'Asia/Shanghai',
        serviceWorkers: 'block',
        hasTouch
    })
    const page = await context.newPage()
    await page.clock.install({ time: new Date(day + 'T14:00:00+08:00') })
    const overrides = new Map(initialOverrides)
    const requests = []
    const model = {
        allowed: [...allowed],
        center,
        todo: structuredClone(todos),
        prefEntries: ['todo', 'diary'],
        prefRevision: 1
    }
    const roles = { admin: ['admin'], common: ['common'], readonly: ['common'], combined: ['admin', 'common'] }[mode]
    const permissions = { readonly: [], common: ['px:life:todo:add', 'px:life:todo:edit'] }[mode] || ['*:*:*']

    await context.addInitScript(({ preference, forcedMode, dark }) => {
        if (sessionStorage.getItem('v2-fixture')) return
        sessionStorage.setItem('v2-fixture', '1')
        localStorage.setItem('Admin-Token', 'test-workbench-v2')
        localStorage.setItem('App-Theme', dark ? 'dark' : 'light')
        if (preference) localStorage.setItem('pnkx-home-view', preference)
        else localStorage.removeItem('pnkx-home-view')
        if (forcedMode) localStorage.setItem('pnkx-force-mode', forcedMode)
        else localStorage.removeItem('pnkx-force-mode')
    }, { preference, forcedMode, dark })

    await context.routeWebSocket(/.*/, ws => ws.close())
    await context.route('**/*', async route => {
        const request = route.request()
        const parsed = new URL(request.url())
        if (parsed.origin !== baseUrl) return route.abort()
        if (!parsed.pathname.startsWith('/dev-api/')) return route.continue()
        const endpoint = parsed.pathname.slice('/dev-api'.length)
        requests.push({ method: request.method(), endpoint, query: Object.fromEntries(parsed.searchParams) })

        const overridden = overrides.get(endpoint)
        if (overridden) {
            if (overridden.gate) await overridden.gate
            return route.fulfill({ status: overridden.status || 200, json: overridden.json })
        }

        const query = parsed.searchParams
        if (endpoint === '/admin/toDo' && request.method() === 'PUT') {
            const update = request.postDataJSON()
            const row = model.todo.find(r => r.id === update.id)
            if (row) Object.assign(row, update)
        }
        if (endpoint === '/life/action-center/preferences' && request.method() === 'PUT') {
            const payload = request.postDataJSON()
            model.prefEntries = payload.entries || []
            model.prefRevision++
            return route.fulfill({ json: { code: 200, data: { entries_json: JSON.stringify(model.prefEntries), revision: model.prefRevision } } })
        }
        if (endpoint.startsWith('/charge/instances/failures/') || endpoint.startsWith('/reminder/events/')) {
            return route.fulfill({ json: { code: 200, data: {} } })
        }

        const acData = actionCenterPayload || {
            canEdit: mode !== 'readonly',
            todoCount: model.todo.length,
            todos: model.todo.filter(r => !r.status),
            generationFailures: [{ id: 901, source_name: '家庭宽带月租', due_date: day, attempt_count: 1, next_retry_at: day + ' 18:00:00' }],
            meals: [{ id: 801, title: '番茄牛腩', servings: 2 }],
            commemorations: [{ id: 601, name: '相识纪念日', daysLeft: 12, date: '2026-12-20', preparations: [] }],
            reminders: [{ id: 50, title: '续费提醒', state: 'open', readAt: null, revision: 1 }]
        }

        const responses = {
            '/getInfo': {
                roles, permissions,
                user: {
                    userId: 1, userName: 'fixture', nickName: '走查管理员',
                    avatar: 'data:image/svg+xml,%3Csvg xmlns=%22http://www.w3.org/2000/svg%22 width=%2240%22 height=%2240%22%3E%3Crect width=%2240%22 height=%2240%22 fill=%22%232563EB%22/%3E%3C/svg%3E'
                }
            },
            '/getRouters': { data: buildRoutes(model.allowed) },
            '/system/notice/getUnreadNoticeList': unreadNotices,
            '/system/notice/list': pageOf(homeNotices),
            '/system/notice/60': { data: baseNotice },
            '/life/features': { data: { actionCenterV2: model.center, chargeInstanceV2: true, reminderEventV2: true, operationPlanV2: true } },
            '/life/action-center/preferences': { data: { entries_json: JSON.stringify(model.prefEntries), revision: model.prefRevision } },
            '/life/action-center/spaces': { data: [{ id: 2, group_name: '温馨小家' }] },
            '/life/action-center': { data: query.get('scope') === 'group' ? { ...acData, meals: [{ id: 802, title: '家庭火锅', servings: 4 }] } : acData },
            '/admin/toDo/list': pageOf(model.todo.filter(row => query.get('status') !== '1' ? !row.status : row.status)),
            '/admin/toDo/getLabelList': { data: ['生活'] },
            '/admin/message/getMessageExamine': pageOf(baseMessages),
            '/admin/link/list': pageOf(baseLinks),
            '/bookkeeping/record/list': pageOf(bills),
            '/bookkeeping/record/701': { data: bills[0] },
            '/calendar/month': { data: calendarEvents },
            '/reminder/notifications': { data: reminders },
            '/reminder/unread/count': { data: reminders.length },
            '/shoppingList/list': pageOf([{ id: 10, name: '家用采购' }, { id: 20, name: '旅行用品' }]),
            '/shoppingTodo/101': { data: { items: [], canEdit: true, completed: false } },
            '/shoppingItem/list': pageOf(shoppingItems.filter(i => !query.get('listId') || String(i.listId) === query.get('listId'))),
            '/reminder/today': {
                data: {
                    todo: model.todo.filter(row => !row.status),
                    commemorationDays: { upcoming: [{ name: '相识纪念日', date: '2026-12-20', repeat: true, daysLeft: 12 }] },
                    loversCards: { cards: [{ title: '周末电影券', description: '双人观影', confirm: false }] },
                    timeline: { todayEvents: [{ sourceType: 'todo', sourceId: 102, title: '写周报', appRoute: '/pages/todo/edit?id=102' }] }
                }
            }
        }
        const linkedTodo = endpoint.match(/^\/admin\/toDo\/(\d+)$/)
        const body = linkedTodo
            ? { data: model.todo.find(row => String(row.id) === linkedTodo[1]) }
            : (responses[endpoint] ?? { data: [], rows: [], total: 0 })
        await route.fulfill({ json: Array.isArray(body) ? body : { code: 200, ...body } })
    })

    await page.goto(baseUrl + path)
    return { page, context, overrides, requests, model }
}

const card = (page, key) => page.locator(`[data-card="${key}"]`)
const loaded = async page => {
    await expect(card(page, 'shopping').getByText('牛奶')).toBeVisible({ timeout: 25000 })
    await expect(card(page, 'bill').getByText('＋¥5,000.00').first()).toBeVisible()
}

async function swipe(page, locator, direction) {
    const box = await locator.boundingBox()
    assert.ok(box && box.height > 40, 'touch area must be visible')
    const x = Math.round(box.x + box.width / 2)
    const top = Math.round(box.y + box.height * 0.15)
    const bottom = Math.round(box.y + box.height * 0.85)
    const [start, end] = direction === 'up' ? [bottom, top] : [top, bottom]
    const device = await page.context().newCDPSession(page)
    try {
        await device.send('Input.dispatchTouchEvent', { type: 'touchStart', touchPoints: [{ x, y: start }] })
        for (let step = 1; step <= 6; step++) {
            const y = Math.round(start + (end - start) * step / 6)
            await device.send('Input.dispatchTouchEvent', { type: 'touchMove', touchPoints: [{ x, y }] })
        }
        await device.send('Input.dispatchTouchEvent', { type: 'touchEnd', touchPoints: [] })
    } finally {
        await device.detach()
    }
}

async function assertZeroOuterScroll(page, label) {
    const metrics = await page.evaluate(() => {
        const doc = document.documentElement
        const appMain = document.querySelector('.app-main')
        const mBody = document.querySelector('.m-app__body')
        const homePage = document.querySelector('.home-page')
        return {
            docDiffY: doc.scrollHeight - doc.clientHeight,
            docDiffX: doc.scrollWidth - doc.clientWidth,
            winY: window.scrollY,
            appMainDiffY: appMain ? appMain.scrollHeight - appMain.clientHeight : 0,
            appMainDiffX: appMain ? appMain.scrollWidth - appMain.clientWidth : 0,
            appMainTop: appMain ? appMain.scrollTop : 0,
            mBodyDiffY: mBody ? mBody.scrollHeight - mBody.clientHeight : 0,
            homePageDiffY: homePage ? homePage.scrollHeight - homePage.clientHeight : 0,
            mBodyDiffX: mBody ? mBody.scrollWidth - mBody.clientWidth : 0,
            homePageDiffX: homePage ? homePage.scrollWidth - homePage.clientWidth : 0,
            outerOffset: [window.scrollX, appMain?.scrollLeft, mBody?.scrollTop, mBody?.scrollLeft,
                homePage?.scrollTop, homePage?.scrollLeft].filter(Number.isFinite)
        }
    })
    assert.ok(metrics.docDiffY <= 1, `${label}: docDiffY=${metrics.docDiffY}`)
    assert.ok(metrics.docDiffX <= 1, `${label}: docDiffX=${metrics.docDiffX}`)
    assert.equal(metrics.winY, 0, `${label}: window.scrollY=${metrics.winY}`)
    assert.ok(metrics.appMainDiffY <= 1, `${label}: appMainDiffY=${metrics.appMainDiffY}`)
    assert.ok(metrics.appMainDiffX <= 1, `${label}: appMainDiffX=${metrics.appMainDiffX}`)
    assert.equal(metrics.appMainTop, 0, `${label}: appMainTop=${metrics.appMainTop}`)
    assert.ok(metrics.mBodyDiffY <= 1, `${label}: mBodyDiffY=${metrics.mBodyDiffY}`)
    assert.ok(metrics.homePageDiffY <= 1, `${label}: homePageDiffY=${metrics.homePageDiffY}`)
    assert.ok(metrics.mBodyDiffX <= 1 && metrics.homePageDiffX <= 1, `${label}: horizontal overflow`)
    assert.ok(metrics.outerOffset.every(offset => offset === 0), `${label}: outer offsets=${metrics.outerOffset}`)
    return metrics
}

async function verifyBrowserZoom() {
    const testDir = await mkdtemp(join(tmpdir(), 'pnkx-workbench-zoom-'))
    const extension = join(testDir, 'extension')
    let context
    try {
        await mkdir(extension)
        await writeFile(join(extension, 'manifest.json'), JSON.stringify({
            manifest_version: 3,
            name: 'Workbench zoom test',
            version: '1.0',
            permissions: ['tabs'],
            background: { service_worker: 'zoom.js' }
        }))
        await writeFile(join(extension, 'zoom.js'), 'chrome.runtime.onInstalled.addListener(() => {});\n')
        context = await chromium.launchPersistentContext(join(testDir, 'profile'), {
            channel: 'chromium',
            viewport: { width: 1440, height: 900 },
            timezoneId: 'Asia/Shanghai',
            args: [`--disable-extensions-except=${extension}`, `--load-extension=${extension}`]
        })
        const worker = context.serviceWorkers()[0] || await context.waitForEvent('serviceworker')
        const { page } = await scenario({ browserContext: context })
        await loaded(page)
        for (const zoom of [1.25, 1.5]) {
            const applied = await worker.evaluate(async ({ url, zoom }) => {
                const tab = (await chrome.tabs.query({})).find(tab => tab.url === url)
                await chrome.tabs.setZoom(tab.id, zoom)
                return chrome.tabs.getZoom(tab.id)
            }, { url: page.url(), zoom })
            assert.equal(applied, zoom)
            await expect.poll(() => page.evaluate(() => innerWidth)).toBe(Math.round(1440 / zoom))
            const metrics = await assertZeroOuterScroll(page, `AC-07 browser zoom ${zoom * 100}%`)
            const viewport = await page.evaluate(() => [innerWidth, innerHeight])
            console.log(`  [AC-07] Chromium zoom=${zoom * 100}% CSS viewport=${viewport.join('x')} ${JSON.stringify(metrics)}`)
        }
    } finally {
        await context?.close()
        await rm(testDir, { recursive: true, force: true })
    }
}

const failed = []
const selectedCase = process.env.WORKBENCH_CASE
const captureMode = process.env.WORKBENCH_CAPTURE
async function check(name, run) {
    if (captureMode || (selectedCase && !name.startsWith(selectedCase))) return
    try {
        await run()
        console.log('PASS', name)
    } catch (error) {
        console.error('FAIL', name, error)
        failed.push(name)
    } finally {
        await Promise.all(browser.contexts().map(ctx => ctx.close()))
    }
}

async function captureViews(mode) {
    const evidenceDir = process.env.WORKBENCH_EVIDENCE_DIR
    assert.ok(evidenceDir && ['before', 'after'].includes(mode), 'Provide an evidence directory and capture mode')
    const output = join(evidenceDir, mode)
    await mkdir(output, { recursive: true })

    async function capture(page, name) {
        await page.mouse.move(page.viewportSize().width - 5, page.viewportSize().height - 5)
        await expect(page.locator('#nprogress')).toHaveCount(0)
        await page.evaluate(() => document.fonts.ready)
        await page.screenshot({ path: join(output, name + '.png'), animations: 'disabled' })
        const metrics = await page.evaluate(() => {
            const rect = selector => {
                const node = document.querySelector(selector)
                if (!node?.getClientRects().length) return null
                const { top, bottom, width, height } = node.getBoundingClientRect()
                return { top, bottom, width, height }
            }
            const overflow = selector => {
                const node = document.querySelector(selector)
                return node ? { y: node.scrollHeight - node.clientHeight, x: node.scrollWidth - node.clientWidth } : null
            }
            return {
                document: overflow('html'), appMain: overflow('.app-main'),
                mobileBody: overflow('.m-app__body'), mobileHome: overflow('.home-page'),
                grid: rect('.wb-grid'), center: rect('.action-center'),
                cards: Object.fromEntries([...document.querySelectorAll('[data-card]')].map(
                    el => [el.dataset.card, rect(`[data-card="${el.dataset.card}"]`)])),
                mobile: Object.fromEntries(['page', 'stage', 'notice', 'todo', 'bill', 'reminder', 'shopping-slot'].map(
                    key => [key, rect(`.home-${key}`)]))
            }
        })
        console.log(JSON.stringify({ mode, name, ...metrics }))
    }

    for (const dark of [false, true]) {
        const theme = dark ? 'dark' : 'light'
        for (const [width, height] of [[1440, 900], [1920, 1080], [1024, 768], [768, 900]]) {
            const { page, context } = await scenario({ width, height, dark })
            if (width === 768 && mode === 'after') {
                await expect(card(page, 'pending')).toContainText(baseTodos[0].content)
            } else {
                await loaded(page)
            }
            const prefix = `${width}x${height}`
            if (width === 1024) {
                await capture(page, `${prefix}-pc-expanded-${theme}`)
                await page.locator('#hamburger-container').click()
                await expect(page.locator('.app-wrapper')).toHaveClass(/hideSidebar/)
                await expect.poll(async () => Math.round((await page.locator('.main-container').boundingBox()).x)).toBe(54)
                await capture(page, `${prefix}-pc-collapsed-${theme}`)
            } else if (width === 768) {
                await capture(page, `${prefix}-pc-${theme}`)
                const drawer = page.getByRole('button', { name: '菜单', exact: true })
                await drawer.click()
                await expect(page.getByRole('dialog', { name: '后台导航' })).toBeFocused()
                await capture(page, `${prefix}-pc-drawer-${theme}`)
                await page.keyboard.press('Escape')
                await expect(drawer).toBeFocused()
                if (mode === 'after') await page.locator('[data-wb-section="shopping"]').click()
                else await card(page, 'shopping').scrollIntoViewIfNeeded()
                await expect(card(page, 'shopping')).toContainText('牛奶')
                await capture(page, `${prefix}-pc-shopping-${theme}`)
            } else {
                await capture(page, `${prefix}-classic-${theme}`)
                if (width === 1440) {
                    if (mode === 'after') await page.getByRole('button', { name: /更多/ }).click()
                    await page.getByRole(mode === 'after' ? 'menuitem' : 'button', { name: '切换到行动中心' }).click()
                    await expect(page.locator('.action-center')).toContainText('家庭宽带月租')
                    await capture(page, `${prefix}-center-${theme}`)
                }
            }
            await context.close()
        }
        for (const [width, height] of [[768, 900], [390, 844]]) {
            const { page, context } = await scenario({ width, height, dark, forcedMode: width === 768 ? 'mobile' : null })
            await expect(page).toHaveURL(/\/m\/home$/)
            await expect(page.locator('.home-notice')).toContainText(baseNotice.noticeTitle)
            if (width === 768) {
                await expect(page.locator('.home-bill')).toContainText('5,000.00')
                await expect(page.locator('.shopping-card')).toContainText('牛奶')
            }
            await capture(page, `${width}x${height}-mobile-${theme}`)
            if (width === 768) {
                await page.locator('.home-hero__chip').click()
                await expect(page.locator('.action-center')).toContainText('家庭宽带月租')
                await capture(page, `${width}x${height}-mobile-center-${theme}`)
            }
            await context.close()
        }
    }
}

try {
    if (captureMode) await captureViews(captureMode)
    // AC-01: 1440x900 & 1920x1080, light/dark, tagsView on/off, fixedHeader on/off, zero outer scroll, all 5 footers in viewport, bottom alignment
    await check('AC-01 desktop fixed viewport, zero outer scroll, alignment, tagsView/fixedHeader/themes', async () => {
        const toggles = [true, false]
        const matrix = [[1440, 900], [1920, 1080]].flatMap(([width, height]) =>
            toggles.flatMap(dark => toggles.flatMap(tagsView => toggles.map(fixedHeader =>
                ({ width, height, dark, tagsView, fixedHeader })))))
        for (const cfg of matrix) {
            const { page, context } = await scenario({ ...cfg, hasTouch: true })
            await loaded(page)
            await expect(page.locator('html')).toHaveAttribute('data-theme', cfg.dark ? 'dark' : 'light')
            if (!cfg.tagsView || !cfg.fixedHeader) {
                await page.locator('.avatar-container .avatar-wrapper').click()
                await page.getByRole('menuitem', { name: '布局设置' }).click()
                const drawer = page.locator('.drawer-container')
                await expect(drawer).toBeVisible()
                for (const [label, enabled] of [['开启 Tags-Views', cfg.tagsView], ['固定 Header', cfg.fixedHeader]]) {
                    const control = drawer.locator('.drawer-item', { hasText: label }).getByRole('switch')
                    if (await control.getAttribute('aria-checked') !== String(enabled)) {
                        await control.press('Enter')
                    }
                    await expect(control).toHaveAttribute('aria-checked', String(enabled))
                }
                await page.locator('.rightPanel-background').click({ position: { x: 10, y: 10 } })
                await expect(drawer).toHaveCount(0)
            }
            await expect(page.locator('#tags-view-container')).toHaveCount(Number(cfg.tagsView))
            await expect(page.locator('.fixed-header')).toHaveCount(Number(cfg.fixedHeader))
            const metrics = await assertZeroOuterScroll(page, `${cfg.width}x${cfg.height} dark=${cfg.dark} tags=${cfg.tagsView} fixed=${cfg.fixedHeader}`)

            // Wheel on outer toolbar -> zero outer scroll
            const toolbar = page.locator('.wb-toolbar')
            const toolbarBox = await toolbar.boundingBox()
            await page.mouse.move(toolbarBox.x + 10, toolbarBox.y + 20)
            await page.mouse.wheel(0, 500)
            await assertZeroOuterScroll(page, `${cfg.width}x${cfg.height} after wheel`)
            await swipe(page, toolbar, 'up')
            await assertZeroOuterScroll(page, `${cfg.width}x${cfg.height} after touch`)

            // Primary + Secondary + More visible in viewport
            for (const loc of [
                page.locator('.wb-primary'),
                page.getByRole('link', { name: '记一笔' }),
                page.getByRole('button', { name: /更多/ })
            ]) {
                const box = await loc.boundingBox()
                assert.ok(box && box.y >= 0 && box.y + box.height <= cfg.height, 'top action out of viewport')
            }

            // All 5 card footers visible inside viewport
            const footers = [
                card(page, 'pending').locator('.wb-card-footer'),
                card(page, 'bill').getByRole('link', { name: /查看全部账单/ }),
                card(page, 'calendar').getByRole('link', { name: /查看日历/ }),
                card(page, 'reminder').getByRole('link', { name: /查看提醒/ }),
                card(page, 'shopping').getByRole('link', { name: /打开清单/ })
            ]
            for (const f of footers) {
                const box = await f.boundingBox()
                assert.ok(box && box.y >= 0 && box.y + box.height <= cfg.height, 'card footer out of viewport')
            }

            // Left & right column bottom alignment + grid height budget
            const gridBox = await page.locator('.wb-grid').boundingBox()
            const billBox = await card(page, 'bill').boundingBox()
            const shoppingBox = await card(page, 'shopping').boundingBox()
            assert.ok(Math.abs((billBox.y + billBox.height) - (shoppingBox.y + shoppingBox.height)) <= 1,
                `bottom misaligned: bill=${billBox.y + billBox.height}, shopping=${shoppingBox.y + shoppingBox.height}`)
            const expectedGrid = cfg.height - (cfg.tagsView ? 130 : 96) - toolbarBox.height
            assert.ok(Math.abs(gridBox.height - expectedGrid) <= 1,
                `grid height=${gridBox.height}, expected=${expectedGrid}`)
            console.log(`  [AC-01] ${cfg.width}x${cfg.height} dark=${cfg.dark} tags=${cfg.tagsView} fixed=${cfg.fixedHeader}: grid=${gridBox.height}px billBottom=${billBox.y + billBox.height} shoppingBottom=${shoppingBox.y + shoppingBox.height} ${JSON.stringify(metrics)}`)
            await context.close()
        }
    })

    // AC-02: Dual view (Action Center via "更多", reload restore, return classic, zero scroll, 5 sections, spaces, pin management, capability off/500)
    await check('AC-02 dual views, more menu switch, action center sections, space, pins, fallback', async () => {
        const { page, model, overrides, requests } = await scenario({ center: true })
        await loaded(page)
        assert.equal(await page.evaluate(() => localStorage.getItem('pnkx-home-view')), null)

        // Open "更多" menu and switch to Action Center
        await page.getByRole('button', { name: /更多/ }).click()
        const switchItem = page.getByRole('menuitem', { name: '切换到行动中心' })
        await expect(switchItem).toBeVisible()
        await switchItem.click()
        await expect(page.locator('.action-center')).toBeVisible()
        await assertZeroOuterScroll(page, 'AC-02 center active')

        // Default section is "必须处理" when urgent items exist
        await expect(page.locator('[data-ac-section="urgent"]')).toHaveAttribute('aria-selected', 'true')
        await expect(page.locator('.action-center')).toContainText('交房租')
        await expect(page.locator('.action-center')).toContainText('家庭宽带月租')
        await page.getByRole('button', { name: '采购清单与进度' }).click()
        const procurement = page.getByRole('dialog', { name: '采购清单' })
        await expect(procurement).toContainText('尚未关联商品')
        await page.keyboard.press('Escape')
        await expect(procurement).toBeHidden()
        await page.getByRole('button', { name: '重试', exact: true }).click()
        await expect.poll(() => requests.some(r => r.endpoint === '/charge/instances/failures/901/retry' && r.method === 'POST')).toBe(true)

        // Visit every section
        for (const [sec, expectedText] of [
            ['todo', '写周报'],
            ['meal', '番茄牛腩'],
            ['commemoration', '相识纪念日'],
            ['reminder', '续费提醒']
        ]) {
            await page.locator(`[data-ac-section="${sec}"]`).click()
            await expect(page.locator('.action-center')).toContainText(expectedText)
            await assertZeroOuterScroll(page, `AC-02 section=${sec}`)
        }

        // Switch space to family
        await page.getByRole('combobox', { name: '切换空间' }).selectOption('2')
        await page.locator('[data-ac-section="meal"]').click()
        await expect(page.locator('.action-center')).toContainText('家庭火锅')

        // Pin management dialog
        await page.getByRole('button', { name: '管理入口' }).click()
        const dialog = page.getByRole('dialog', { name: '管理常用入口' })
        await expect(dialog).toBeVisible()
        await dialog.getByText('购物', { exact: true }).click()
        await dialog.getByRole('button', { name: '保存顺序' }).click()
        await expect(dialog).toBeHidden()
        assert.ok(model.prefEntries.includes('shopping'))

        // Reload restores center view
        await page.reload()
        await expect(page.locator('.action-center')).toBeVisible()
        await assertZeroOuterScroll(page, 'AC-02 center after reload')

        // Return to classic workbench via direct header button
        await page.getByRole('button', { name: '返回生活工作台' }).click()
        await loaded(page)
        await assertZeroOuterScroll(page, 'AC-02 returned classic')

        // Switch back to center, then disable capability & test 500 fallback
        await page.getByRole('button', { name: /更多/ }).click()
        await page.getByRole('menuitem', { name: '切换到行动中心' }).click()
        await expect(page.locator('.action-center')).toBeVisible()
        model.center = false
        await page.reload()
        await loaded(page)
        await page.getByRole('button', { name: /更多/ }).click()
        await expect(page.getByRole('menuitem', { name: '切换到行动中心' })).toHaveCount(0)

        overrides.set('/life/features', { status: 500, json: { code: 500 } })
        await page.reload()
        await loaded(page)
        assert.equal(await page.evaluate(() => localStorage.getItem('pnkx-home-view')), 'center')
    })

    // AC-03: Role matrix & permission revocation refresh
    await check('AC-03 role matrix (admin/common/readonly/none/combined) and 403 revocation', async () => {
        const common = await scenario({ mode: 'common', allowed: ['todo', 'calendar', 'reminder'] })
        await expect(common.page.getByRole('heading', { name: '我的待办' })).toBeVisible()
        await expect(common.page.locator('.wb-primary')).toHaveText('新建待办')
        await expect(card(common.page, 'pending').getByRole('button', { name: '完成', exact: true })).toHaveCount(4)
        assert.ok(!common.requests.some(r => r.endpoint === '/admin/getAllToDo' || r.endpoint === '/bookkeeping/record/list'))
        await assertZeroOuterScroll(common.page, 'AC-03 common')
        await common.context.close()

        const readonly = await scenario({ mode: 'readonly', allowed: ['todo'] })
        await expect(readonly.page.locator('.wb-primary')).toHaveText('查看待办')
        await expect(card(readonly.page, 'pending').getByRole('button', { name: '完成', exact: true })).toHaveCount(0)
        await card(readonly.page, 'pending').getByRole('link', { name: '查看', exact: true }).first().click()
        await expect(readonly.page.getByRole('heading', { name: '交房租' })).toBeVisible()
        await expect(readonly.page.locator('.fab-save')).toHaveCount(0)
        await readonly.context.close()

        const none = await scenario({ mode: 'readonly', allowed: [], center: true, preference: 'center' })
        await expect(none.page.getByText('暂无可访问模块，请联系管理员')).toBeVisible()
        await expect(none.page.getByRole('link', { name: '个人设置' })).toBeVisible()
        await expect(none.page.getByRole('button', { name: /更多/ })).toHaveCount(0)
        await none.context.close()

        const combined = await scenario({ mode: 'combined' })
        await loaded(combined.page)
        await expect(combined.page.getByRole('heading', { name: '今日待处理' })).toHaveCount(1)
        await expect(combined.page.getByRole('heading', { name: '我的待办' })).toHaveCount(0)
        combined.model.allowed = combined.model.allowed.filter(k => k !== 'bill')
        combined.overrides.set('/bookkeeping/record/list', { json: { code: 403 } })
        await card(combined.page, 'bill').getByRole('button', { name: '刷新今日账单' }).click()
        await expect(card(combined.page, 'bill')).toContainText('当前账号无查看权限')
        await expect(combined.page.getByRole('link', { name: '记一笔' })).toHaveCount(0)
        await expect.poll(() => combined.requests.filter(r => r.endpoint === '/getRouters').length).toBe(2)
    })

    // AC-04: 1024x768 expanded/collapsed & 768x900 drawer Esc/overlay + section switcher to shopping
    await check('AC-04 1024x768 sidebar/wrap and 768x900 drawer Esc/overlay + section panel', async () => {
        const { page } = await scenario({ width: 1024, height: 768 })
        await loaded(page)
        await assertZeroOuterScroll(page, 'AC-04 1024x768 expanded')
        const toolbar = await page.locator('.wb-toolbar').boundingBox()
        assert.equal(toolbar.height, 44, 'toolbar actions should fit in one row at 1024')
        await expect(card(page, 'calendar').locator('.wb-week-compact')).toBeVisible()

        // Collapse sidebar
        await page.locator('#hamburger-container').click()
        await page.waitForTimeout(300)
        await assertZeroOuterScroll(page, 'AC-04 1024x768 collapsed')

        // 768x900 default PC -> single-column section panel + drawer
        await page.setViewportSize({ width: 768, height: 900 })
        await expect(page.locator('.wb-section-tabs')).toBeVisible()
        await assertZeroOuterScroll(page, 'AC-04 768x900 PC')
        const singleCardBox = await card(page, 'pending').boundingBox()
        assert.ok(singleCardBox.height >= 614, `768 PC card must have at least 614px of height, got ${singleCardBox.height}px`)

        // Drawer open/Esc/overlay focus return
        const menu = page.getByRole('button', { name: '菜单', exact: true })
        await expect(menu).toHaveAttribute('aria-expanded', 'false')
        await menu.focus()
        await page.keyboard.press('Enter')
        await expect(page.getByRole('dialog', { name: '后台导航' })).toBeFocused()
        await expect(page.getByRole('button', { name: '快捷菜单' })).toBeHidden()
        await page.keyboard.press('Escape')
        await expect(menu).toBeFocused()
        await menu.click()
        await page.locator('.drawer-bg').click({ position: { x: 500, y: 100 } })
        await expect(menu).toBeFocused()

        // Switch through section tabs to shopping card
        await page.locator('[data-wb-section="shopping"]').click()
        await expect(card(page, 'shopping')).toBeVisible()
        await expect(card(page, 'shopping').getByRole('link', { name: /打开清单/ })).toBeInViewport()
        await assertZeroOuterScroll(page, 'AC-04 768x900 shopping section')
    })

    await check('日程日期切换', async () => {
        const { page, requests } = await scenario({ width: 1920, height: 1050, calendarEvents: [
            { date: '2026-12-07', title: '周一日程', sourceType: 'todo', sourceId: 103 },
            { date: '2026-12-09', title: '周三日程', sourceType: 'todo', sourceId: 104 }
        ] })
        const calendar = card(page, 'calendar')
        await expect(calendar.getByText('今天暂无日程')).toBeVisible({ timeout: 25000 })
        const monday = calendar.locator('.wb-week-cell').first()
        const tuesday = calendar.locator('.wb-week-cell').nth(1)
        const wednesday = calendar.locator('.wb-week-cell').nth(2)
        const calendarRequestCount = () => requests.filter(r => r.endpoint === '/calendar/month').length
        const initialRequests = calendarRequestCount()

        await monday.click()
        await expect(calendar.getByText('周一日程')).toBeVisible()
        await expect(monday).toHaveAttribute('aria-pressed', 'true')
        await expect(tuesday).toHaveAttribute('aria-current', 'date')
        await expect(tuesday).toHaveAttribute('aria-pressed', 'false')
        await expect(calendar.getByText('周三日程')).toHaveCount(0)
        assert.equal(calendarRequestCount(), initialRequests)

        const detail = calendar.getByRole('link', { name: '查看', exact: true })
        await detail.click()
        await expect(page).toHaveURL(/\/mytool\/todo\?id=103$/)
        await page.getByRole('button', { name: '返回工作台' }).click()
        await expect(monday).toHaveAttribute('aria-pressed', 'true')
        await expect(detail).toBeFocused()

        await wednesday.press('Enter')
        await expect(calendar.getByText('周三日程')).toBeVisible()
        await expect(calendar.getByText('周一日程')).toHaveCount(0)
        await calendar.locator('.wb-week-cell').nth(3).click()
        await expect(calendar.getByText('12月10日暂无日程')).toBeVisible()
        await tuesday.click()
        await expect(calendar.getByText('今天暂无日程')).toBeVisible()
    })

    // AC-05: Detail return restores view, section, filter, inner card scroll, trigger focus, removed item fallback, 767.98px split
    await check('AC-05 detail return restores section, filter, inner scroll, focus, removed item & 767 split', async () => {
        const longPendingTodos = Array.from({ length: 4 }, (_, i) => ({
            id: 101 + i,
            content: `超长待办标题样本第 ${i + 1} 项——用于撑开卡片内滚动容器以验证返回恢复位置与焦点`,
            status: false,
            planEndTime: i === 0 ? '2026-12-06 18:00:00' : day + ' 17:00:00',
            createTime: '2026-12-04 08:00:00'
        }))
        const calendarEvents = Array.from({ length: 32 }, (_, index) => ({
            date: day, title: `日程 ${index + 1}`, sourceType: 'todo', sourceId: 101 + index % 4
        }))
        const { page, requests } = await scenario({ width: 1440, height: 900, todos: longPendingTodos, calendarEvents })
        await loaded(page)

        // A real overflowing list restores its exact position independently of the pending filter.
        const filter = page.getByRole('combobox', { name: '待处理筛选' })
        await filter.selectOption('todo')
        const scroller = page.locator('[data-wb-scroll="calendar"]')
        const trigger = card(page, 'calendar').getByRole('link', { name: '查看', exact: true }).nth(12)
        await trigger.focus()
        const savedScroll = await scroller.evaluate(el => el.scrollTop)
        assert.ok(savedScroll > 0, 'calendar must be scrolled before opening the detail')
        await page.keyboard.press('Enter')
        await expect(page).toHaveURL(/\/mytool\/todo\?id=101$/)
        const billCountBeforeBack = requests.filter(r => r.endpoint === '/bookkeeping/record/list').length

        await page.getByRole('button', { name: '返回工作台' }).click()
        await expect(page).toHaveURL(/\/index$/)
        await expect(filter).toHaveValue('todo')
        await expect(trigger).toBeFocused()
        assert.equal(requests.filter(r => r.endpoint === '/bookkeeping/record/list').length, billCountBeforeBack)
        assert.equal(await scroller.evaluate(el => el.scrollTop), savedScroll)
        console.log(`  [AC-05] PC calendar scroll restored at ${savedScroll}px`)

        // Cross 767.98px breakpoint while in detail & return
        await page.setViewportSize({ width: 768, height: 900 })
        await page.locator('[data-wb-section="shopping"]').click()
        await page.getByRole('combobox', { name: '筛选购物清单' }).selectOption('10')
        const shoppingLink = card(page, 'shopping').getByRole('link', { name: /打开清单/ })
        await shoppingLink.click()
        await expect(page).toHaveURL(/\/mytool\/shopping\?listId=10$/)
        await page.getByRole('button', { name: '返回工作台' }).click()
        await expect(page.locator('[data-wb-section="shopping"]')).toHaveAttribute('aria-selected', 'true')
        await expect(page.getByRole('combobox', { name: '筛选购物清单' })).toHaveValue('10')
        await expect(shoppingLink).toBeFocused()
        await shoppingLink.click()
        await expect(page).toHaveURL(/\/mytool\/shopping\?listId=10$/)
        await page.setViewportSize({ width: 1440, height: 900 })
        await page.getByRole('button', { name: '返回工作台' }).click()
        await expect(page.getByRole('heading', { name: '购物清单' })).toBeFocused()
        await page.setViewportSize({ width: 768, height: 900 })

        // Cross 767.98px on todo detail
        await page.locator('[data-wb-section="pending"]').click()
        await page.locator('[data-workbench-trigger="todo-101"]').click()
        await expect(page).toHaveURL(/\/mytool\/todo\?id=101$/)
        await page.setViewportSize({ width: 767, height: 900 })
        await expect(page).toHaveURL(/\/m\/todo\/edit\?id=101$/)
        await page.setViewportSize({ width: 768, height: 900 })
        await expect(page).toHaveURL(/\/mytool\/todo\?id=101$/)
        await page.getByRole('button', { name: '返回工作台' }).click()
        await expect(page.locator('[data-workbench-trigger="todo-101"]')).toBeFocused()

        // Complete todo (removes item) -> fallback focus to card heading
        await card(page, 'pending').locator('li').first().getByRole('button', { name: '完成' }).click()
        await expect(page.getByRole('heading', { name: '今日待处理' })).toBeFocused()

        // Direct bookmark visit -> 返回列表
        await page.goto(baseUrl + '/mytool/todo?id=102')
        await page.getByRole('button', { name: '返回列表' }).click()
        await expect(page).toHaveURL(/\/mytool\/todo$/)

        const meals = Array.from({ length: 20 }, (_, i) => ({ id: i + 1, title: `餐饮计划 ${i + 1}`, servings: 2 }))
        const center = await scenario({ preference: 'center', actionCenterPayload: { meals } })
        await center.page.locator('[data-ac-section="meal"]').click()
        const centerTrigger = center.page.locator('[data-workbench-trigger="center-plan-16"]')
        await centerTrigger.focus()
        const centerScroll = center.page.locator('[data-wb-scroll="center"]')
        const savedCenterScroll = await centerScroll.evaluate(el => el.scrollTop)
        assert.ok(savedCenterScroll > 0, 'action list must be scrolled before opening the plan')
        await center.page.keyboard.press('Enter')
        await expect(center.page).toHaveURL(/\/mytool\/lifeManager\?tab=meal$/)
        await center.page.getByRole('button', { name: '返回工作台' }).click()
        await expect(center.page.locator('[data-ac-section="meal"]')).toHaveAttribute('aria-selected', 'true')
        await expect(centerTrigger).toBeFocused()
        assert.equal(await centerScroll.evaluate(el => el.scrollTop), savedCenterScroll)
        console.log(`  [AC-05] PC action center scroll restored at ${savedCenterScroll}px`)

        const mobileTodos = Array.from({ length: 28 }, (_, i) => ({
            ...baseTodos[1], id: 201 + i, content: `手机版待办 ${i + 1}`
        }))
        const mobile = await scenario({ width: 390, height: 844, todos: mobileTodos })
        const mobileSelector = mobile.page.getByRole('combobox', { name: '首页分区' })
        await expect(mobileSelector).toHaveValue('notice')
        await mobileSelector.selectOption('todo')
        const mobileTrigger = mobile.page.locator('[data-home-trigger="todo-218"]')
        const mobileScroll = mobile.page.locator('[data-home-scroll="todo"]')
        await mobileTrigger.focus()
        const savedMobileScroll = await mobileScroll.evaluate(el => el.scrollTop)
        assert.ok(savedMobileScroll > 0, 'mobile todo list must scroll before opening details')
        await mobile.page.keyboard.press('Enter')
        await expect(mobile.page).toHaveURL(/\/m\/todo\/edit\?id=218$/)
        await mobile.page.goBack()
        await expect(mobileTrigger).toBeFocused()
        await expect(mobileSelector).toHaveValue('todo')
        assert.equal(await mobileScroll.evaluate(el => el.scrollTop), savedMobileScroll)
        await mobileTrigger.press('Enter')
        await expect(mobile.page).toHaveURL(/\/m\/todo\/edit\?id=218$/)
        mobile.model.todo.find(row => row.id === 218).status = true
        await mobile.page.goBack()
        await expect(mobile.page.locator('.home-todo [data-home-heading]')).toBeFocused()
        await expect(mobileTrigger).toHaveCount(0)
        console.log(`  [AC-05] mobile todo scroll restored at ${savedMobileScroll}px; removed row falls back to card heading`)

        const crossMode = await scenario({ width: 768, height: 900 })
        await crossMode.page.locator('[data-wb-section="shopping"]').click()
        await crossMode.page.getByRole('combobox', { name: '筛选购物清单' }).selectOption('10')
        await card(crossMode.page, 'shopping').getByRole('link', { name: /打开清单/ }).click()
        await expect(crossMode.page).toHaveURL(/\/mytool\/shopping\?listId=10$/)
        await crossMode.page.setViewportSize({ width: 767, height: 900 })
        await expect(crossMode.page).toHaveURL(/\/m\/shopping-list\/detail\?id=10$/)
        await crossMode.page.goBack()
        await expect(crossMode.page).toHaveURL(/\/m\/home$/)
        await expect(crossMode.page.locator('.shopping-card [data-home-heading]')).toBeFocused()
        await expect(crossMode.page.locator('.shopping-card__picker')).toContainText('家用采购')
        console.log('  [AC-05] 768 PC shopping detail → 767 mobile detail → mobile home, selected list and heading restored')
    })

    // AC-06: Five cards loading, empty, uncached error, cached error, 403, retry always visible, layout never pushed
    await check('AC-06 five cards loading/empty/uncached+cached error/403 without pushing column height', async () => {
        const seeds = {
            pending: ['/admin/toDo/list', '交房租', pageOf([]), '目前没有待处理事项'],
            bill: ['/bookkeeping/record/list', '＋¥5,000.00', pageOf([]), '今天还没有账单记录'],
            calendar: ['/calendar/month', '写周报', { data: [] }, '今天暂无日程'],
            reminder: ['/reminder/notifications', '续费提醒', { data: [] }, '你目前没有未读提醒'],
            shopping: ['/shoppingList/list', '牛奶', pageOf([]), '暂无待购物品']
        }

        // Initial loading + empty
        let finishLoad
        const gate = new Promise(r => { finishLoad = r })
        const firstVisit = await scenario({
            allowed: Object.keys(modules).filter(k => !['message', 'friendlink', 'notice'].includes(k)),
            initialOverrides: Object.values(seeds).map(([ep, , empty]) => [ep, { gate, json: { code: 200, ...empty } }])
        })
        for (const key of Object.keys(seeds)) {
            await expect(card(firstVisit.page, key)).toHaveAttribute('aria-busy', 'true')
            await expect(card(firstVisit.page, key).locator('.wb-placeholder')).toBeVisible()
        }
        await assertZeroOuterScroll(firstVisit.page, 'AC-06 loading')
        finishLoad()
        for (const [key, [, , , emptyLabel]] of Object.entries(seeds)) {
            await expect(card(firstVisit.page, key)).toContainText(emptyLabel)
        }
        await expect(card(firstVisit.page, 'bill').getByText('¥0.00', { exact: true })).toHaveCount(2)
        await firstVisit.context.close()

        // Uncached initial failure -> retry visible, zero outer scroll
        const uncachedFail = await scenario({
            allowed: Object.keys(modules).filter(k => !['message', 'friendlink', 'notice'].includes(k)),
                initialOverrides: Object.values(seeds).map(([endpoint]) => [endpoint, { status: 500, json: { code: 500 } }])
        })
        for (const key of Object.keys(seeds)) {
            await expect(card(uncachedFail.page, key)).toContainText('加载失败')
            await expect(card(uncachedFail.page, key).getByRole('button', { name: '重试' })).toBeInViewport()
        }
        await assertZeroOuterScroll(uncachedFail.page, 'AC-06 uncached fail')
        await uncachedFail.context.close()

        // Cached failure + retry recovery + 403 for all 5 cards
        for (const [key, [endpoint, content, empty, emptyLabel]] of Object.entries(seeds)) {
            const { page, context, overrides } = await scenario({
                allowed: Object.keys(modules).filter(k => !['message', 'friendlink', 'notice'].includes(k))
            })
            await loaded(page)
            const beforeBottom = (await card(page, 'shopping').boundingBox()).y + (await card(page, 'shopping').boundingBox()).height
            const current = card(page, key)
            await expect(current.getByText(content, { exact: true }).first()).toBeVisible()

            overrides.set(endpoint, { status: 500, json: { code: 500 } })
            await current.getByRole('button', { name: /^刷新/ }).click()
            await expect(current).toContainText('上次更新')
            await expect(current.getByText(content, { exact: true }).first()).toBeVisible()
            await expect(current.getByRole('button', { name: '重试' })).toBeVisible()
            await assertZeroOuterScroll(page, `AC-06 cached fail ${key}`)
            const afterBottom = (await card(page, 'shopping').boundingBox()).y + (await card(page, 'shopping').boundingBox()).height
            assert.ok(Math.abs(afterBottom - beforeBottom) <= 1, `failure pushed bottom: ${beforeBottom} -> ${afterBottom}`)

            overrides.set(endpoint, { json: { code: 200, ...empty } })
            await current.getByRole('button', { name: '重试' }).click()
            await expect(current).toContainText(emptyLabel)

            overrides.set(endpoint, { status: 403, json: { code: 403 } })
            await current.getByRole('button', { name: /^刷新/ }).click()
            await expect(current).toContainText('当前账号无查看权限')
            await expect(current.getByRole('link')).toHaveCount(0)
            await context.close()
        }
    })

    // AC-07: Long titles, long amounts, long lists, multi-source pending menu, wheel/keyboard inner reachability, 125% & 150% zoom
    await check('AC-07 long content/lists inner scroll, multi-source pending menu, more menu, 125%/150% zoom', async () => {
        const longItems = Array.from({ length: 12 }, (_, i) => ({
            id: 500 + i,
            listId: 10,
            name: `超长商品名称第${i + 1}项用于测试单行省略与卡片内部滚动可达性验证`,
            quantity: i + 1
        }))
        const longEvents = Array.from({ length: 8 }, (_, i) => ({
            date: day,
            title: `今日超长日程安排第${i + 1}项：季度复盘与跨部门协同会议`,
            sourceType: 'todo',
            sourceId: 102
        }))
        const longBills = [
            { id: 701, money: '987654321.99', typeDifference: '0', payTime: day + ' 12:00:00', typeObject: { typeName: '超长账单分类名称测试项目收入', typeDifference: '0' }, accountObject: { accountName: '企业主账户' } },
            { id: 702, money: '12345678.50', typeDifference: '1', payTime: day + ' 11:00:00', typeObject: { typeName: '超长账单支出项目', typeDifference: '1' }, accountObject: { accountName: '日用账户' } },
            { id: 703, money: '100.00', typeDifference: '2', payTime: day + ' 09:00:00', typeObject: { typeName: '转账', typeDifference: '2' }, accountObject: { accountName: '日用账户' }, otherAccountObject: { accountName: '储蓄账户' } }
        ]

        const { page } = await scenario({
            width: 1440,
            height: 900,
            hasTouch: true,
            shoppingItems: longItems,
            calendarEvents: longEvents,
            bills: longBills,
            unreadNotices: [baseNotice]
        })
        await expect(card(page, 'shopping').getByText(/超长商品名称第1项/)).toBeVisible({ timeout: 20000 })
        await expect(card(page, 'bill').getByText('＋¥987,654,321.99', { exact: true })).toHaveCount(2)
        await expect(card(page, 'bill').getByText('−¥12,345,678.50', { exact: true })).toHaveCount(2)
        await expect(card(page, 'bill').getByText('¥100.00', { exact: true })).toBeInViewport()
        await assertZeroOuterScroll(page, 'AC-07 long content initial')

        // Wheel inside shopping card scrolls shopping list to last item while outer page stays 0
        const shopScroll = page.locator('[data-wb-scroll="shopping"]')
        const shopBox = await shopScroll.boundingBox()
        await page.mouse.move(shopBox.x + shopBox.width / 2, shopBox.y + shopBox.height / 2)
        for (let i = 0; i < 12; i++) await page.mouse.wheel(0, 120)
        const scrolledShop = await shopScroll.evaluate(el => el.scrollTop)
        assert.ok(scrolledShop > 0, `shopping card should scroll internally, got scrollTop=${scrolledShop}`)
        await expect(card(page, 'shopping').getByText(/超长商品名称第12项/)).toBeInViewport()
        await assertZeroOuterScroll(page, 'AC-07 after shopping wheel')

        await shopScroll.evaluate(el => { el.scrollTop = 0 })
        for (let i = 0; i < 12; i++) {
            await swipe(page, shopScroll, 'up')
            if (await shopScroll.evaluate(el => el.scrollTop >= el.scrollHeight - el.clientHeight - 1)) break
        }
        await expect(card(page, 'shopping').getByText(/超长商品名称第12项/)).toBeInViewport()
        await assertZeroOuterScroll(page, 'AC-07 after shopping touch')

        // Keyboard focus into last calendar item scrolls calendar card only
        const lastCalLink = card(page, 'calendar').getByRole('link', { name: '查看' }).last()
        await lastCalLink.focus()
        await expect(lastCalLink).toBeInViewport()
        await assertZeroOuterScroll(page, 'AC-07 after calendar keyboard focus')

        // Pending multi-source "查看全部" menu
        const pendingAllBtn = card(page, 'pending').getByRole('button', { name: /查看全部/ })
        await pendingAllBtn.click()
        for (const label of ['待办列表', '留言列表', '友链列表', '通知列表']) {
            await expect(page.getByRole('menuitem', { name: label })).toBeVisible()
        }
        await page.keyboard.press('Escape')
        await expect(pendingAllBtn).toBeFocused()
        const pendingFilter = page.getByRole('combobox', { name: '待处理筛选' })
        for (const [type, destination] of [['message', '/blog/message'], ['friendlink', '/blog/friendlink']]) {
            await pendingFilter.selectOption(type)
            await expect(card(page, 'pending').getByRole('link', { name: /^查看全部/ })).toHaveAttribute('href', destination)
        }
        await pendingFilter.selectOption('all')

        // Top "更多" menu opens & closes with Escape
        const moreBtn = page.getByRole('button', { name: /更多/ })
        await moreBtn.click()
        await expect(page.getByRole('menuitem', { name: '新建待办' })).toBeVisible()
        await page.keyboard.press('Escape')
        await expect(moreBtn).toBeFocused()

        await verifyBrowserZoom()
    })

    // AC-08: 768x900 forced mobile & 390x844 default mobile (/index -> /m/home), light/dark, zero scroll, no-notice expand, forced PC loop
    await check('AC-08 768 forced mobile & 390 default mobile zero scroll, controls, action center, forced PC', async () => {
        // 768x900 forced mobile light & dark
        for (const dark of [false, true]) {
            const { page, context } = await scenario({ width: 768, height: 900, forcedMode: 'mobile', path: '/index', dark, center: true })
            await expect(page).toHaveURL(/\/m\/home$/)
            await expect(page.locator('html')).toHaveAttribute('data-theme', dark ? 'dark' : 'light')
            await expect(page.locator('.m-app__tabbar')).toBeVisible()
            await expect(page.locator('.home-fab')).toHaveCount(0)
            const mobileMetrics = await assertZeroOuterScroll(page, `AC-08 768 mobile dark=${dark}`)

            // Verify 696px budget & dual columns
            const stageBox = await page.locator('.home-stage').boundingBox()
            const noticeBox = await page.locator('.home-notice').boundingBox()
            const todoBox = await page.locator('.home-todo').boundingBox()
            const reminderBox = await page.locator('.home-reminder').boundingBox()
            assert.ok(Math.abs(stageBox.height - 696) <= 4, `768 mobile stage=${stageBox.height}, expected~696`)
            assert.ok(Math.abs(noticeBox.height - 132) <= 4, `768 mobile notice=${noticeBox.height}, expected~132`)
            assert.ok(todoBox.x < reminderBox.x, 'todo should be left column, reminder right column')
            assert.ok(Math.abs(todoBox.height - 270) <= 4, `768 mobile todo=${todoBox.height}, expected~270`)
            const homeBox = await page.locator('.home-page').boundingBox()
            assert.equal(homeBox.width, 680)
            console.log(`  [AC-08] 768 mobile dark=${dark} width=${homeBox.width}px stage=${stageBox.height}px notice=${noticeBox.height}px todo=${todoBox.height}px ${JSON.stringify(mobileMetrics)}`)

            // Header search, reminder, quick menu reachable
            await page.getByRole('button', { name: '搜索', exact: true }).click()
            await expect(page).toHaveURL(/\/m\/search$/)
            await page.goBack()
            await expect(page.getByRole('button', { name: '搜索', exact: true })).toBeFocused()
            await page.getByRole('button', { name: '提醒', exact: true }).click()
            await expect(page).toHaveURL(/\/m\/reminder$/)
            await page.goBack()
            await expect(page.getByRole('button', { name: '提醒', exact: true })).toBeFocused()
            const quickBtn = page.getByRole('button', { name: '快捷菜单', exact: true })
            await quickBtn.click()
            for (const label of ['AI助手', '写日记', '记待办', '记一笔', '刷新首页']) {
                await expect(page.getByRole('menuitem', { name: label })).toBeVisible()
            }
            await page.keyboard.press('Escape')
            await expect(quickBtn).toBeFocused()

            // Switch to mobile Action Center -> zero outer scroll
            await page.locator('.home-hero__chip').click()
            await expect(page.locator('.action-center')).toBeVisible()
            await assertZeroOuterScroll(page, `AC-08 768 mobile center dark=${dark}`)
            for (const key of ['urgent', 'todo', 'meal', 'commemoration', 'reminder']) {
                await page.locator(`[data-ac-section="${key}"]`).click()
                await expect(page.locator(`[data-ac-section="${key}"]`)).toHaveAttribute('aria-selected', 'true')
            }
            await page.getByRole('button', { name: '返回生活工作台' }).click()
            await expect(page.locator('.home-todo')).toBeVisible()
            await context.close()
        }

        // 768x900 forced mobile WITHOUT notice -> dual columns get full 696px
        const noNotice = await scenario({ width: 768, height: 900, forcedMode: 'mobile', path: '/index', homeNotices: [] })
        await expect(noNotice.page).toHaveURL(/\/m\/home$/)
        await expect(noNotice.page.locator('.home-notice')).toHaveCount(0)
        const expandedTodo = await noNotice.page.locator('.home-todo').boundingBox()
        assert.ok(expandedTodo.height > 320, `without notice todo height should expand, got ${expandedTodo.height}`)
        await assertZeroOuterScroll(noNotice.page, 'AC-08 768 mobile no-notice')
        await noNotice.context.close()

        // 390x844 default mobile light & dark -> single-card section selector
        for (const dark of [false, true]) {
            const { page, context } = await scenario({ width: 390, height: 844, path: '/index', dark, center: true })
            await expect(page).toHaveURL(/\/m\/home$/)
            await expect(page.locator('.m-app__tabbar')).toBeVisible()
            await expect(page.locator('.workbench-dashboard')).toHaveCount(0)
            const mobileMetrics = await assertZeroOuterScroll(page, `AC-08 390 mobile dark=${dark}`)
            const stageBox = await page.locator('.home-stage').boundingBox()
            console.log(`  [AC-08] 390 mobile dark=${dark} stage=${stageBox.height}px ${JSON.stringify(mobileMetrics)}`)

            const selector = page.getByRole('combobox', { name: '首页分区' })
            await expect(selector).toBeVisible()
            for (const [val, cardSel] of [
                ['notice', '.home-notice'],
                ['todo', '.home-todo'],
                ['bill', '.home-bill'],
                ['reminder', '.home-reminder'],
                ['shopping', '.home-shopping-slot']
            ]) {
                await selector.selectOption(val)
                await expect(page.locator(cardSel)).toBeVisible()
                await assertZeroOuterScroll(page, `AC-08 390 section=${val} dark=${dark}`)
            }
            await page.getByRole('button', { name: '快捷菜单' }).click()
            await page.getByRole('menuitem', { name: '切换到行动中心' }).click()
            await expect(page.getByRole('combobox', { name: '行动中心分区' })).toBeVisible()
            await assertZeroOuterScroll(page, `AC-08 390 mobile center dark=${dark}`)
            await page.getByRole('button', { name: '返回生活工作台' }).click()

            await page.locator('.m-app__tabbar').getByText('生活助手').click()
            await expect(page).toHaveURL(/\/m\/function$/)
            await context.close()
        }

        // 390x844 forced PC loop
        const forcedPc = await scenario({ width: 390, height: 844, forcedMode: 'pc', path: '/index' })
        await expect(forcedPc.page).toHaveURL(/\/index$/)
        await expect(forcedPc.page.getByRole('main', { name: '生活工作台' })).toBeVisible()
        await expect(forcedPc.page.getByRole('combobox', { name: '工作台分区' })).toBeVisible()
        await assertZeroOuterScroll(forcedPc.page, 'AC-08 390 forced PC')
        await forcedPc.context.close()
        const forceQuery = await scenario({ width: 768, height: 900, path: '/index?force=mobile' })
        await expect(forceQuery.page).toHaveURL(/\/m\/home\?force=mobile$/)
        assert.equal(await forceQuery.page.evaluate(() => localStorage.getItem('pnkx-force-mode')), 'mobile')
        await forceQuery.context.close()

        const pull = await scenario({
            width: 768, height: 900, forcedMode: 'mobile',
            todos: Array.from({ length: 18 }, (_, index) => ({ ...baseTodos[0], id: 201 + index }))
        })
        const pullScroller = pull.page.locator('[data-home-scroll="todo"]')
        await expect(pullScroller.getByRole('link')).toHaveCount(18)
        await pullScroller.evaluate(el => { el.scrollTop = el.scrollHeight - el.clientHeight })
        const beforeSwipe = await pullScroller.evaluate(el => el.scrollTop)
        const reminderRequests = () => pull.requests.filter(r => r.endpoint === '/reminder/today').length
        const beforeRequests = reminderRequests()
        await swipe(pull.page, pullScroller, 'down')
        await expect.poll(() => pullScroller.evaluate(el => el.scrollTop)).toBeLessThan(beforeSwipe)
        assert.equal(reminderRequests(), beforeRequests)
        await pullScroller.evaluate(el => { el.scrollTop = 0 })
        await swipe(pull.page, pullScroller, 'down')
        await expect.poll(reminderRequests).toBe(beforeRequests + 1)
        await assertZeroOuterScroll(pull.page, 'AC-08 mobile pull refresh')
    })
} finally {
    await browser.close()
}

assert.deepEqual(failed, [], '未通过的用例')
if (!captureMode) console.log(selectedCase ? `${selectedCase} CHECK PASSED` : 'ALL V2 AC-01 ~ AC-08 CHECKS PASSED!')
