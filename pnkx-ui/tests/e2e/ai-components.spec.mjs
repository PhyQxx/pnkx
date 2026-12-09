import { readFileSync } from 'node:fs'
import { test, expect } from './helpers/setup.mjs'
import { loginAs, clearForceMode, setStream, overrideRoute, clearRequests, waitForRequest } from './helpers/mock.mjs'
const token = 'test-token-ai-components'

async function send(page, text) {
    await page.locator('.chat-sender [contenteditable="true"]').fill(text)
    await page.getByRole('button', { name: '发送消息', exact: true }).click()
}

test.beforeEach(async ({ page }) => {
    await clearRequests(token)
    await overrideRoute(token, 'GET', '/aiModel/list', { code: 200, rows: [{ id: 2, modelName: '测试模型', isDefault: '1' }] })
    const routers = JSON.parse(readFileSync(new URL('../mock-server/fixtures/auth.json', import.meta.url)))['GET /getRouters']
    await overrideRoute(token, 'GET', '/getRouters', { code: 200, data: [...routers.data, {
        path: '/ai', component: 'Layout', name: 'AiMenu', meta: { title: 'AI' }, children: [
            { path: 'chat', name: 'AiChat', component: 'px/ai/chat/index', meta: { title: 'AI对话' } }
        ]
    }] })
    await loginAs(page, token)
    await clearForceMode(page)
    await overrideRoute(token, 'GET', '/ai/chat/sessions', { code: 200, data: [] })
    await overrideRoute(token, 'GET', '/ai/tools', { code: 200, data: [{ name: 'note' }, { name: 'analysis' }] })
})

for (const surface of ['page', 'floating']) {
    test(`${surface}: real progress, markdown, stop and failure recovery`, async ({ page }, testInfo) => {
        test.skip(surface === 'floating' && testInfo.project.name !== 'desktop')
        const desktop = testInfo.project.name === 'desktop'
        const url = surface === 'floating' ? '/index?force=pc' : desktop ? '/ai/chat?force=pc' : '/m/ai/chat'
        await page.goto(url)
        if (surface === 'floating') {
            await page.getByRole('button', { name: '快捷菜单', exact: true }).hover()
            await page.locator('.quick-action-item').filter({ hasText: 'AI' }).click()
        }
        const editor = page.locator('.chat-sender [contenteditable="true"]')
        await expect(editor).toBeVisible()
        await page.locator('.sender-tools .el-switch').click()
        await setStream(token, '/ai/chat/stream', [
            { event: 'tool-progress', data: JSON.stringify({ id: 'budget-1', title: '查询预算', status: 'loading' }), delay: 50 },
            { event: 'tool-progress', data: JSON.stringify({ id: 'budget-1', title: '查询预算', status: 'success' }), delay: 400 },
            { data: '**可用预算800元**', delay: 200 }, { data: '[DONE]', delay: 0 }
        ])
        await send(page, '分析预算')
        await waitForRequest(token, r => r.path === '/ai/chat/stream' && r.body?.modelId === 2 && r.body?.thinking === true)
        await expect(page.getByText('查询预算', { exact: true })).toBeVisible()
        await expect(page.locator('.chat-messages strong')).toHaveText('可用预算800元')
        await expect(page.getByRole('button', { name: '停止生成', exact: true })).toHaveCount(0)
        await expect(editor).toHaveText('')
        // Long generation is actually disconnected and late chunks cannot mutate another turn.
        await setStream(token, '/ai/chat/stream', [
            { data: '部分回复', delay: 50 }, { data: '不应出现的后续', delay: 3000 }, { data: '[DONE]', delay: 0 }
        ])
        await send(page, '慢速请求')
        await expect(page.getByText('部分回复', { exact: true })).toBeVisible()
        const disconnected = page.waitForEvent('requestfailed', r => r.url().includes('/ai/chat/stream'))
        await page.getByRole('button', { name: '停止生成', exact: true }).click()
        await disconnected
        await expect(page.getByText('已停止生成', { exact: true })).toBeVisible()
        await expect(editor).toHaveText('慢速请求')
        // HTTP errors restore input, retry uses the original question and never auto-confirms.
        await page.route('**/dev-api/ai/chat/stream', route => route.fulfill({ status: 503, body: 'unavailable' }))
        await send(page, '失败保留输入')
        await expect(page.getByText('回复失败，可重新发送。')).toBeVisible()
        await expect(editor).toHaveText('失败保留输入')
        await page.unroute('**/dev-api/ai/chat/stream')
        await setStream(token, '/ai/chat/stream', [{ data: '重试成功', delay: 30 }, { data: '[DONE]', delay: 0 }])
        await page.getByRole('button', { name: '重新发送', exact: true }).last().click()
        await expect(page.getByText('重试成功', { exact: true })).toBeVisible()
        await expect(page.getByText('不应出现的后续')).toHaveCount(0)
        expect(await page.evaluate(() => document.documentElement.scrollWidth > innerWidth)).toBe(false)
        await page.screenshot({ path: testInfo.outputPath(`ai-${surface}.png`) })
    })
}

test('desktop sessions: group, paginate, failed switch can recover, delete keeps active selection', async ({ page }, testInfo) => {
    test.skip(testInfo.project.name !== 'desktop')
    const sessions = Array.from({ length: 30 }, (_, i) => ({ sessionId: `session_${i}`, title: `历史会话${i}`, lastId: 100 - i, lastTime: '2026-12-08 12:00:00' }))
    let failMessages = false
    let failDelete = true
    await page.route('**/dev-api/ai/chat/sessions**', route => {
        if (route.request().method() === 'DELETE') return route.fulfill({ status: failDelete ? 503 : 200, json: { code: failDelete ? 503 : 200 } })
        const before = new URL(route.request().url()).searchParams.get('beforeId')
        return route.fulfill({ json: { code: 200, data: before ? [{ sessionId: 'older', title: '更早的会话', lastId: 50 }] : sessions } })
    })
    await page.route('**/dev-api/ai/chat/messages**', route => {
        if (route.request().method() !== 'GET') return route.fulfill({ json: { code: 200, data: { id: 1000 } } })
        if (failMessages) return route.fulfill({ status: 503, json: { code: 503 } })
        const params = new URL(route.request().url()).searchParams
        const before = params.get('beforeId')
        const session = params.get('sessionId')
        const rows = session === 'session_0' && !before ? Array.from({ length: 50 }, (_, i) => ({ id: 100 + i, role: i % 2 ? 'assistant' : 'user', content: `历史消息${i}` })) : [{ id: 50, role: 'assistant', content: before ? '更早的一条消息' : '会话加载成功' }]
        return route.fulfill({ json: { code: 200, data: rows } })
    })
    await page.goto('/ai/chat?force=pc')
    await expect(page.getByText('历史消息49', { exact: true })).toBeVisible()
    await expect(page.getByText('2026-12-08', { exact: true })).toBeVisible()
    await page.getByRole('button', { name: '加载更早消息' }).click()
    // The older message may remain above the scroll viewport; inspect text in the list.
    await expect(page.locator('.chat-messages')).toContainText('更早的一条消息')
    await expect(page.getByRole('button', { name: '加载更早消息' })).toHaveCount(0)
    await page.locator('.elx-conversations .el-scrollbar__wrap').evaluate(el => { el.scrollTop = el.scrollHeight })
    await expect(page.getByText('更早的会话', { exact: true })).toBeVisible()
    failMessages = true
    await page.getByText('更早的会话', { exact: true }).click()
    await expect(page.getByText('历史消息加载失败', { exact: true })).toBeVisible()
    await expect(page.locator('.chat-sender [contenteditable]')).toHaveAttribute('contenteditable', 'false')
    failMessages = false
    await page.getByRole('button', { name: '重新加载', exact: true }).click()
    await expect(page.getByText('会话加载成功', { exact: true })).toBeVisible()
    await expect(page.locator('.chat-sender [contenteditable]')).toHaveAttribute('contenteditable', 'true')
    const older = page.locator('.elx-conversations-item').filter({ hasText: '更早的会话' })
    await older.locator('.el-dropdown').click()
    await page.getByRole('menuitem', { name: '删除会话' }).click()
    await expect(older).toBeVisible()
    failDelete = false
    await older.locator('.el-dropdown').click()
    await page.getByRole('menuitem', { name: '删除会话' }).click()
    await expect(older).toHaveCount(0)
    await expect(page.getByText('历史消息49', { exact: true })).toBeVisible()
})

test('floating welcome: long prompts wrap and panel fits desktop, narrow and short windows', async ({ page }, testInfo) => {
    test.skip(testInfo.project.name !== 'desktop')
    await overrideRoute(token, 'GET', '/ai/tools', { code: 200, data: ['bookkeeping', 'todo', 'diary_write', 'analysis'].map(name => ({ name })) })
    await page.goto('/index?force=pc')
    await page.getByRole('button', { name: '快捷菜单', exact: true }).hover()
    await page.locator('.quick-action-item').filter({ hasText: 'AI' }).click()
    const panel = page.getByRole('dialog', { name: 'AI 助手', exact: true })
    await expect(panel.locator('.elx-prompts__item')).toHaveCount(4)
    await panel.locator('.header-title').click()
    await page.mouse.move(0, 0)
    for (const viewport of [{ width: 1440, height: 900 }, { width: 390, height: 844 }, { width: 320, height: 560 }]) {
        await page.setViewportSize(viewport)
        await expect(panel).toBeVisible()
        const rect = await panel.boundingBox()
        expect(rect.x).toBeGreaterThanOrEqual(0)
        expect(rect.y).toBeGreaterThanOrEqual(0)
        expect(rect.x + rect.width).toBeLessThanOrEqual(viewport.width)
        expect(rect.y + rect.height).toBeLessThanOrEqual(viewport.height)
        for (const selector of ['.ai-panel-header', '.assistant-welcome', '.elx-prompts__items', '.ai-panel-footer']) {
            expect(await panel.locator(selector).evaluate(el => el.scrollWidth <= el.clientWidth + 1), `${selector} at ${viewport.width}`).toBe(true)
        }
        const items = await panel.locator('.elx-prompts__item').evaluateAll(nodes => nodes.map(n => ({ x: n.getBoundingClientRect().x, y: n.getBoundingClientRect().y })))
        expect(items[0].y).toBe(items[1].y)
        expect(items[2].y).toBeGreaterThan(items[0].y)
        await page.screenshot({ path: testInfo.outputPath(`assistant-welcome-${viewport.width}.png`), animations: 'disabled' })
        if (viewport.height < 600) {
            await panel.locator('.assistant-welcome').evaluate(el => { el.scrollTop = el.scrollHeight })
            await expect(panel.locator('.elx-prompts__item').last()).toBeInViewport()
            await expect(panel.getByRole('button', { name: '发送消息' })).toBeInViewport()
            await page.screenshot({ path: testInfo.outputPath('assistant-welcome-short-scrolled.png'), animations: 'disabled' })
        }
    }
    await panel.getByRole('button', { name: '关闭 AI 助手' }).click()
    await expect(panel).toHaveCount(0)
    await page.getByRole('button', { name: '快捷菜单', exact: true }).click()
    await expect(page.locator('.quick-action-menu')).toBeVisible()
})


test('floating overlays: model options and tool dialog stay above the assistant', async ({ page }, testInfo) => {
    test.skip(testInfo.project.name !== 'desktop')
    await overrideRoute(token, 'GET', '/aiModel/list', { code: 200, rows: [
        { id: 2, modelName: '测试模型', isDefault: '1' }, { id: 3, modelName: 'GLM-PHY' }
    ] })
    await page.goto('/index?force=pc')
    await page.getByRole('button', { name: '快捷菜单', exact: true }).hover()
    await page.locator('.quick-action-item').filter({ hasText: 'AI' }).click()
    const panel = page.getByRole('dialog', { name: 'AI 助手', exact: true })
    await panel.locator('.header-title').click()
    const assistantZ = await page.locator('.ai-assistant').evaluate(el => Number(getComputedStyle(el).zIndex))
    await panel.locator('.sender-tools .el-select').click()
    const option = page.getByRole('option', { name: 'GLM-PHY', exact: true })
    await expect(option).toBeVisible()
    expect(await option.evaluate(el => Number(getComputedStyle(el.closest('.el-popper')).zIndex))).toBeGreaterThan(assistantZ)
    // Visibility alone misses occlusion by another stacking context.
    expect(await option.evaluate(el => {
        const r = el.getBoundingClientRect()
        return el.contains(document.elementFromPoint(r.x + r.width / 2, r.y + r.height / 2))
    })).toBe(true)
    await page.screenshot({ path: testInfo.outputPath('assistant-model-dropdown.png'), animations: 'disabled' })
    await option.click()
    await expect(panel.locator('.sender-tools .el-select')).toContainText('GLM-PHY')
    await panel.getByRole('button', { name: '工具目录', exact: true }).click()
    const catalog = page.getByRole('dialog', { name: 'AI 工具目录', exact: true })
    await expect(catalog).toBeVisible()
    expect(await catalog.evaluate(el => Number(getComputedStyle(el.closest('.el-overlay')).zIndex))).toBeGreaterThan(assistantZ)
    await catalog.locator('.el-dialog__headerbtn').click()
    await expect(catalog).not.toBeVisible()
})
