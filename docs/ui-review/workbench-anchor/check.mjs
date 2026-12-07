import assert from 'node:assert/strict'
import { createRequire } from 'node:module'
import { fileURLToPath } from 'node:url'

const require = createRequire(new URL('../../../pnkx-ui/package.json', import.meta.url))
const { chromium, expect } = require('@playwright/test')
const fixedUrl = process.env.WORKBENCH_URL || 'http://127.0.0.1:47127'
const baselineUrl = process.env.WORKBENCH_BASE_URL || 'http://127.0.0.1:47126'
const screenshot = name => fileURLToPath(new URL(name + '.png', import.meta.url))
const browser = await chromium.launch()

const day = '2026-12-07'
const todo = [
    { id: 101, content: '交房租', status: false, planEndTime: '2026-12-06 18:00:00', createTime: '2026-12-04 08:00:00', performer: '1', label: '生活' },
    { id: 102, content: '写周报', status: false, planEndTime: day + ' 17:00:00', createTime: '2026-12-06 08:00:00' },
    { id: 103, content: '预约年检', status: false, planEndTime: '2026-12-11 10:00:00', createTime: '2026-12-01 08:00:00' }
]
const message = [{ id: 301, nickName: '访客甲', content: '夹具留言', state: '0', createTime: day + ' 10:00:00' }]
const notice = { noticeId: 60, noticeTitle: '工作台使用提醒', noticeContent: '夹具通知', noticeType: '1', createTime: day + ' 07:00:00' }
const bills = [
    [701, '午餐', '1', '25.50', '12:10', '日用账户'],
    [702, '工资', '0', '5000.00', '10:10', '储蓄账户'],
    [703, '转账', '2', '100.00', '09:10', '日用账户', '储蓄账户'],
    [704, '日用品', '1', '115.00', '08:10', '日用账户']
].map(([id, typeName, typeDifference, money, time, accountName, otherName]) => ({
    id, money, typeDifference, payTime: day + ' ' + time + ':00',
    typeObject: { typeName, typeDifference },
    accountObject: { accountName },
    otherAccountObject: otherName && { accountName: otherName }
}))

const modules = {
    todo: ['mytool', 'todo', '待办', 'px/life/todo/index'],
    bill: ['mytool', 'bookkeeping/record', '生活账本', 'px/life/bookkeeping/record'],
    calendar: ['mytool', 'familyCalendar', '家庭日历', 'px/life/calendar/index'],
    reminder: ['mytool', 'reminder', '提醒', 'px/life/reminder/index'],
    shopping: ['mytool', 'shopping', '购物清单', 'px/life/shopping/index'],
    diary: ['mytool', 'diary', '日记', 'px/life/diary/index'],
    message: ['blog', 'message', '留言审核', 'px/blog/message/index'],
    article: ['blog', 'article', '文章', 'px/blog/article/index'],
    articleEdit: ['blog', 'articleedit', '新建文章', 'px/blog/article/edit/index', true],
    notice: ['notice', 'list', '通知', 'system/notice/index'],
    noticeDetail: ['notice', 'noticedetail', '通知详情', 'system/notice/details/index', true]
}
function routes(keys) {
    const groups = {}
    for (const key of keys) {
        const [group, path, title, component, hidden] = modules[key]
        groups[group] ||= { path: '/' + group, name: group, component: 'Layout',
            meta: { title: { mytool: '生活管理', blog: '内容管理', notice: '系统设置' }[group], icon: 'example' },
            redirect: 'noRedirect', alwaysShow: true, children: [] }
        groups[group].children.push({ path, name: 'Fixture-' + key, component, hidden,
            meta: { title, icon: 'edit', noCache: true } })
    }
    return Object.values(groups)
}

const pageOf = rows => ({ rows, total: rows.length })
const reminders = [{ id: 50, title: '续费提醒', status: '0', sendTime: day + ' 09:15:00' }]
const items = [{ id: 39, listId: 10, name: '牛奶', quantity: 2 }, { id: 40, listId: 10, name: '鸡蛋', quantity: 1 }]

async function scenario(options = {}) {
    const { width = 1440, url = fixedUrl, mode = 'admin', allowed = Object.keys(modules), center = false,
        preference, path = '/index', forcedMode, dark = false, initialOverrides = [] } = options
    const context = await browser.newContext({ viewport: { width, height: 900 },
        deviceScaleFactor: 1, timezoneId: 'Asia/Shanghai', serviceWorkers: 'block' })
    const page = await context.newPage()
    if (process.env.WORKBENCH_DEBUG) page.on('pageerror', error => console.error('browser page error', error.message))
    await page.clock.install({ time: new Date(day + 'T14:00:00+08:00') })
    const overrides = new Map(initialOverrides)
    const requests = []
    const model = { allowed, center, todo: structuredClone(todo) }
    const roles = { admin: ['admin'], common: ['common'], readonly: ['common'], combined: ['admin', 'common'] }[mode]
    const permissions = { readonly: [], common: ['px:life:todo:add', 'px:life:todo:edit'] }[mode] || ['*:*:*']
    await context.addInitScript(({ preference, forcedMode, dark }) => {
        if (sessionStorage.getItem('anchor-fixture')) return
        sessionStorage.setItem('anchor-fixture', '1')
        localStorage.setItem('Admin-Token', 'test-workbench-fixture')
        localStorage.setItem('App-Theme', dark ? 'dark' : 'light')
        if (preference) localStorage.setItem('pnkx-home-view', preference)
        if (forcedMode) localStorage.setItem('pnkx-force-mode', forcedMode)
    }, { preference, forcedMode, dark })
    await context.routeWebSocket(/.*/, ws => ws.close())
    await context.route('**/*', async route => {
        const request = route.request()
        const parsed = new URL(request.url())
        if (parsed.origin !== url) return route.abort()
        if (!parsed.pathname.startsWith('/dev-api/')) return route.continue()
        const endpoint = parsed.pathname.slice('/dev-api'.length)
        requests.push(endpoint)
        const overridden = overrides.get(endpoint)
        if (overridden) {
            if (overridden.gate) await overridden.gate
            return route.fulfill({ status: overridden.status || 200, json: overridden.json })
        }
        const query = parsed.searchParams
        if (endpoint === '/admin/toDo' && request.method() === 'PUT') {
            const update = request.postDataJSON()
            const row = model.todo.find(row => row.id === update.id)
            if (row) Object.assign(row, update)
        }
        const responses = {
            '/getInfo': { roles, permissions, user: { userId: 1, userName: 'fixture', nickName: '走查管理员',
                avatar: 'data:image/svg+xml,%3Csvg xmlns=%22http://www.w3.org/2000/svg%22 width=%2240%22 height=%2240%22%3E%3Crect width=%2240%22 height=%2240%22 fill=%22%23DBEAFE%22/%3E%3C/svg%3E' } },
            '/getRouters': { data: routes(model.allowed) },
            '/system/notice/getUnreadNoticeList': [],
            '/system/notice/60': { data: notice },
            '/life/features': { data: { actionCenterV2: model.center } },
            '/life/action-center/preferences': { data: { entries_json: '["todo","diary"]', revision: 1 } },
            '/life/action-center/spaces': { data: [] },
            '/life/action-center': { data: {} },
            '/admin/getAllToDo': { data: { todo: model.todo, message, notice: [], menstruation: [], menstruationAssistantSetting: null } },
            '/admin/toDo/list': pageOf(model.todo.filter(row => query.get('status') !== '1' ? !row.status : row.status)),
            '/admin/toDo/getLabelList': { data: ['生活'] },
            '/admin/message/getMessageExamine': pageOf(message),
            '/bookkeeping/record/list': pageOf(bills),
            '/bookkeeping/record/701': { data: bills[0] },
            '/calendar/month': { data: [{ date: day, title: '写周报', sourceType: 'todo', sourceId: 102 }] },
            '/reminder/notifications': { data: reminders },
            '/reminder/unread/count': { data: 1 },
            '/shoppingList/list': pageOf([{ id: 10, name: '家用采购' }, { id: 20, name: '旅行用品' }]),
            '/shoppingItem/list': pageOf(query.get('listId') === '10' ? items : []),
            '/reminder/today': { data: { todo: model.todo, timeline: {} } }
        }
        const linkedTodo = endpoint.match(/^\/admin\/toDo\/(\d+)$/)
        const body = linkedTodo ? { data: model.todo.find(row => String(row.id) === linkedTodo[1]) } :
            responses[endpoint] || { data: [], rows: [], total: 0 }
        await route.fulfill({ json: Array.isArray(body) ? body : { code: 200, ...body } })
    })
    await page.goto(url + path)
    return { page, context, overrides, requests, model }
}

const card = (page, key) => page.locator(`[data-card="${key}"]`)
const grid = page => page.locator('.wb-grid')
const columns = async page => (await grid(page).evaluate(el => getComputedStyle(el).gridTemplateColumns)).split(' ').length
const loaded = async page => {
    await expect(card(page, 'shopping').getByText('牛奶')).toBeVisible({ timeout: 25000 })
    await expect(card(page, 'bill').getByText('＋¥5,000.00').first()).toBeVisible()
}
const checks = []
async function check(name, run) {
    if (process.env.WORKBENCH_CASE && !name.startsWith(process.env.WORKBENCH_CASE)) return
    try {
        await run()
        console.log('PASS', name)
    } catch (error) {
        console.error('FAIL', name, error)
        checks.push(name)
    } finally {
        await Promise.all(browser.contexts().map(context => context.close()))
    }
}

try {
    await check('1440 and 768 screenshot pairs', async () => {
        for (const width of [1440, 768]) {
            const before = await scenario({ width, url: baselineUrl })
            await expect(before.page.locator('.compact-todos').getByText('写周报', { exact: true })).toBeVisible()
            await expect(before.page.getByText('午餐', { exact: true })).toBeVisible()
            await before.page.screenshot({ path: screenshot(`${width}-before`), animations: 'disabled' })
            await before.context.close()
            const after = await scenario({ width })
            await loaded(after.page)
            await after.page.screenshot({ path: screenshot(`${width}-after`), animations: 'disabled' })
            await after.context.close()
        }
    })

    await check('AC-01 wide layout, hierarchy, actions and order', async () => {
        const { page } = await scenario()
        await loaded(page)
        await expect(page.getByRole('heading', { name: '生活工作台' })).toBeVisible()
        const primary = page.locator('.wb-primary')
        await expect(primary).toHaveCount(1)
        await expect(primary).toHaveText('新建文章')
        const order = await card(page, 'pending').locator('li strong').allTextContents()
        assert.deepEqual(order, ['交房租', '写周报', '审核留言 · 访客甲', '预约年检'])
        assert.equal(await columns(page), 2)
        const bill = await card(page, 'bill').boundingBox()
        const calendar = await card(page, 'calendar').boundingBox()
        assert.ok(bill.x < calendar.x && bill.y + bill.height < 900)
        const nested = await page.locator('.wb-card').evaluateAll(cards =>
            cards.some(card => ['auto', 'scroll'].includes(getComputedStyle(card).overflowY)))
        assert.equal(nested, false)
        await expect(card(page, 'bill')).toContainText('日用账户 → 储蓄账户')
    })

    await check('AC-02 capability and explicit preference', async () => {
        const { page, model, overrides } = await scenario({ center: true })
        const change = page.getByRole('button', { name: '切换到行动中心' })
        await expect(change).toBeVisible()
        assert.equal(await page.evaluate(() => localStorage.getItem('pnkx-home-view')), null)
        await change.click()
        await expect(page.locator('.action-center')).toBeVisible()
        await page.reload()
        await expect(page.locator('.action-center')).toBeVisible()
        model.center = false
        await page.reload()
        await loaded(page)
        await expect(change).toHaveCount(0)
        overrides.set('/life/features', { status: 500, json: { code: 500 } })
        await page.reload()
        await loaded(page)
        await expect(change).toHaveCount(0)
        assert.equal(await page.evaluate(() => localStorage.getItem('pnkx-home-view')), 'center')
    })

    await check('AC-03 role matrix and permission refresh', async () => {
        const common = await scenario({ mode: 'common', allowed: ['todo', 'calendar', 'reminder'] })
        await expect(common.page.getByRole('heading', { name: '我的待办' })).toBeVisible()
        await expect(common.page.locator('.wb-primary')).toHaveText('新建待办')
        await expect(card(common.page, 'pending').getByRole('button', { name: '完成', exact: true })).toHaveCount(3)
        assert.ok(!common.requests.includes('/admin/getAllToDo') && !common.requests.includes('/bookkeeping/record/list'))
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
        await expect(none.page.getByRole('button', { name: '切换到行动中心' })).toHaveCount(0)
        await none.context.close()
        const combined = await scenario({ mode: 'combined' })
        await loaded(combined.page)
        await expect(combined.page.getByRole('heading', { name: '今日待处理' })).toHaveCount(1)
        await expect(combined.page.getByRole('heading', { name: '我的待办' })).toHaveCount(0)
        combined.model.allowed = combined.model.allowed.filter(key => key !== 'bill')
        combined.overrides.set('/bookkeeping/record/list', { json: { code: 403 } })
        await card(combined.page, 'bill').getByRole('button', { name: '刷新今日账单' }).click()
        await expect(card(combined.page, 'bill')).toContainText('当前账号无查看权限')
        await expect(combined.page.getByRole('link', { name: '记一笔' })).toHaveCount(0)
        await expect.poll(() => combined.requests.filter(path => path === '/getRouters').length).toBe(2)
    })

    await check('AC-04 1024 and 768 layout, drawer Escape and overlay', async () => {
        const { page } = await scenario({ width: 1024 })
        await loaded(page)
        assert.equal(await columns(page), 2)
        const title = await page.getByRole('heading', { name: '生活工作台' }).boundingBox()
        const primary = await page.locator('.wb-primary').boundingBox()
        assert.ok(primary.y > title.y + title.height)
        assert.ok(await page.locator('.app-main').evaluate(el => el.scrollWidth <= el.clientWidth))
        await page.setViewportSize({ width: 768, height: 900 })
        assert.equal(await columns(page), 1)
        const menu = page.getByRole('button', { name: '菜单', exact: true })
        await expect(menu).toHaveAttribute('aria-expanded', 'false')
        await menu.focus()
        await page.keyboard.press('Enter')
        await expect(page.getByRole('dialog', { name: '后台导航' })).toBeFocused()
        await page.keyboard.press('Escape')
        await expect(menu).toBeFocused()
        await menu.click()
        await page.locator('.drawer-bg').click({ position: { x: 500, y: 100 } })
        await expect(menu).toBeFocused()
        await expect(page).toHaveURL(/\/index$/)
        await page.setViewportSize({ width: 1024, height: 900 })
        await expect(menu).toHaveAttribute('aria-expanded', 'true')
    })

    await check('AC-05 workbench context, direct details, mutation and 767 split', async () => {
        const { page, requests } = await scenario({ width: 768, center: true })
        const filter = page.getByRole('combobox', { name: '待处理筛选' })
        await filter.selectOption('todo')
        await page.locator('.app-main').evaluate(el => { el.scrollTop = 93 })
        const trigger = page.locator('[data-workbench-trigger="todo-101"]')
        await trigger.focus()
        const scroll = await page.locator('.app-main').evaluate(el => el.scrollTop)
        await page.keyboard.press('Enter')
        await expect(page).toHaveURL(/\/mytool\/todo\?id=101$/)
        await expect(page.locator('.detail-title-input')).toHaveValue('交房租')
        const loadedBills = requests.filter(path => path === '/bookkeeping/record/list').length
        await page.getByRole('button', { name: '返回工作台' }).click()
        await expect(filter).toHaveValue('todo')
        await expect(trigger).toBeFocused()
        assert.ok(scroll > 0)
        assert.equal(await page.locator('.app-main').evaluate(el => el.scrollTop), scroll)
        assert.equal(requests.filter(path => path === '/bookkeeping/record/list').length, loadedBills)
        await trigger.click()
        await expect(page.locator('.detail-title-input')).toHaveValue('交房租')
        await page.setViewportSize({ width: 767, height: 900 })
        if (process.env.WORKBENCH_DEBUG) console.log(await page.evaluate(() => ({
            width: innerWidth, mobile: matchMedia('(max-width: 767.98px)').matches, state: history.state
        })))
        await expect(page).toHaveURL(/\/m\/todo\/edit\?id=101$/)
        await page.setViewportSize({ width: 768, height: 900 })
        await expect(page).toHaveURL(/\/mytool\/todo\?id=101$/)
        await page.getByRole('button', { name: '返回工作台' }).click()
        await expect(trigger).toBeFocused()
        await page.goto(fixedUrl + '/mytool/todo?id=101')
        await page.getByRole('button', { name: '返回列表' }).click()
        await expect(page).toHaveURL(/\/mytool\/todo$/)
        await page.goto(fixedUrl + '/index')
        await card(page, 'pending').locator('li').filter({ hasText: '交房租' }).getByRole('button', { name: '完成' }).click()
        await expect(card(page, 'pending').getByText('交房租')).toHaveCount(0)
        await expect(page.getByRole('heading', { name: '今日待处理' })).toBeFocused()
        await page.getByRole('combobox', { name: '筛选购物清单' }).selectOption('10')
        const shoppingLink = card(page, 'shopping').getByRole('link', { name: '打开清单' })
        await shoppingLink.click()
        await expect(page).toHaveURL(/\/mytool\/shopping\?listId=10$/)
        await page.getByRole('button', { name: '返回工作台' }).click()
        await expect(page.getByRole('combobox', { name: '筛选购物清单' })).toHaveValue('10')
        await expect(shoppingLink).toBeFocused()
    })

    await check('AC-06 independent loading, errors, stale snapshots, retry, empty and 403 for five cards', async () => {
        const seeds = {
            pending: ['/admin/toDo/list', '交房租', pageOf([]), '目前没有待处理事项'],
            bill: ['/bookkeeping/record/list', '＋¥5,000.00', pageOf([]), '今天还没有账单记录'],
            calendar: ['/calendar/month', '写周报', { data: [] }, '今天暂无日程'],
            reminder: ['/reminder/notifications', '续费提醒', { data: [] }, '你目前没有未读提醒'],
            shopping: ['/shoppingList/list', '牛奶', pageOf([]), '暂无待购物品']
        }
        let finishInitialLoad
        const initialGate = new Promise(resolve => { finishInitialLoad = resolve })
        const initialOverrides = Object.values(seeds).map(([endpoint, , empty]) =>
            [endpoint, { gate: initialGate, json: { code: 200, ...empty } }])
        const firstVisit = await scenario({
            allowed: Object.keys(modules).filter(key => key !== 'message'), initialOverrides
        })
        for (const key of Object.keys(seeds)) {
            await expect(card(firstVisit.page, key)).toHaveAttribute('aria-busy', 'true')
            await expect(card(firstVisit.page, key).locator('.wb-placeholder')).toBeVisible()
        }
        finishInitialLoad()
        for (const [key, [, , , emptyLabel]] of Object.entries(seeds)) {
            await expect(card(firstVisit.page, key)).toContainText(emptyLabel)
        }
        await firstVisit.context.close()
        for (const [key, [endpoint, content, empty, emptyLabel]] of Object.entries(seeds)) {
            const { page, context, overrides } = await scenario({ allowed: Object.keys(modules).filter(key => key !== 'message') })
            await loaded(page)
            const current = card(page, key)
            await expect(current.getByText(content, { exact: true }).first()).toBeVisible()
            let release
            const gate = new Promise(resolve => { release = resolve })
            overrides.set(endpoint, { gate, status: 500, json: { code: 500 } })
            await current.getByRole('button', { name: /^刷新/ }).click()
            await expect(current).toHaveAttribute('aria-busy', 'true')
            release()
            await expect(current).toContainText('上次更新')
            await expect(current.getByText(content, { exact: true }).first()).toBeVisible()
            const other = card(page, key === 'bill' ? 'pending' : 'bill')
            await expect(other.getByRole('link').first()).toBeEnabled()
            overrides.set(endpoint, { json: { code: 200, ...empty } })
            await current.getByRole('button', { name: '重试' }).click()
            await expect(current).toContainText(emptyLabel)
            if (key === 'bill') await expect(current.getByText('¥0.00', { exact: true })).toHaveCount(2)
            overrides.set(endpoint, { status: 403, json: { code: 403 } })
            await current.getByRole('button', { name: /^刷新/ }).click()
            await expect(current).toContainText('当前账号无查看权限')
            await expect(current.getByRole('link')).toHaveCount(0)
            await context.close()
        }
    })

    await check('AC-07 dark, visible keyboard focus, 125% / 150% width and last card', async () => {
        const { page } = await scenario()
        await loaded(page)
        await page.getByRole('button', { name: '切换深色' }).click()
        await expect(page.locator('html')).toHaveAttribute('data-theme', 'dark')
        const primary = page.locator('.wb-primary')
        await page.locator('[data-workbench-trigger="bill-add"]').focus()
        await page.keyboard.press('Shift+Tab')
        await expect(primary).toBeFocused()
        assert.equal(await primary.evaluate(el => getComputedStyle(el).outlineWidth), '2px')
        await expect(card(page, 'bill')).toContainText('支出')
        await expect(card(page, 'bill')).toContainText('−¥140.50')
        await expect(card(page, 'bill')).toContainText('转账')
        for (const width of [1152, 960, 768]) {
            await page.setViewportSize({ width, height: 900 })
            assert.ok(await page.locator('.app-main').evaluate(el => el.scrollWidth <= el.clientWidth))
        }
        await card(page, 'shopping').getByRole('link', { name: '打开清单' }).scrollIntoViewIfNeeded()
        await expect(card(page, 'shopping').getByRole('link', { name: '打开清单' })).toBeInViewport()
        await primary.focus()
        await page.keyboard.press('Enter')
        await expect(page).toHaveURL(/\/blog\/articleedit$/)
    })

    await check('AC-08 390 Vant shell, routes and mobile override', async () => {
        for (const path of ['/index', '/m/home']) {
            const { page, context, requests } = await scenario({ width: 390, mode: 'readonly', allowed: ['todo'], path, dark: true })
            await expect(page).toHaveURL(/\/m\/home$/)
            await expect(page.locator('.m-app__tabbar')).toBeVisible()
            await expect(page.locator('.workbench-dashboard')).toHaveCount(0)
            await page.locator('.m-app__tabbar').getByText('生活助手').click()
            await expect(page).toHaveURL(/\/m\/function$/)
            assert.ok(!requests.includes('/admin/getAllToDo'))
            await context.close()
        }
        const { page } = await scenario({ width: 390, forcedMode: 'pc' })
        await expect(page).toHaveURL(/\/index$/)
        await expect(page.getByRole('heading', { name: '生活工作台' })).toBeVisible()
    })
} finally {
    await browser.close()
}

assert.deepEqual(checks, [], '未通过的用例')
