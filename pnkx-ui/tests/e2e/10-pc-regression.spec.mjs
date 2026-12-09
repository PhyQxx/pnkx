import { test, expect, skipUnlessProject } from './helpers/setup.mjs'
import { TOKENS, loginAs, clearForceMode, overrideRoute } from './helpers/mock.mjs'

/**
 * PC 端冒烟回归（desktop 项目）：双端改造后 PC 现状不回归
 */
test.describe('PC 回归', () => {
    test.beforeEach(skipUnlessProject('desktop'))

    test('P1 登录后进入生活工作台并按菜单展示摘要', async ({ page }) => {
        await loginAs(page, 'test-token-pc')
        await clearForceMode(page)
        await page.goto('/index')
        await expect(page.locator('.sidebar-container').first()).toBeVisible({ timeout: 10000 })
        await expect(page.getByRole('main', { name: '生活工作台' })).toBeVisible({ timeout: 8000 })
        await expect(page.getByRole('heading', { name: '今日待处理' })).toBeVisible()
        await expect(page.getByRole('heading', { name: '今日账单' })).toHaveCount(0)
    })

    test('P2 992px 以下侧栏自动收为抽屉，汉堡可展开', async ({ page }) => {
        await loginAs(page, 'test-token-pc')
        await page.goto('/index')
        await expect(page.locator('.sidebar-container').first()).toBeVisible({ timeout: 10000 })
        await page.setViewportSize({ width: 900, height: 800 })
        // ResizeHandler 判定 mobile → hideSidebar 抽屉形态
        await expect(page.locator('.app-wrapper').first()).toHaveClass(/mobile/, { timeout: 6000 })
        await expect(page.locator('.hamburger-container')).toBeVisible()
        await page.locator('.hamburger-container').click()
        await expect(page.locator('.app-wrapper').first()).not.toHaveClass(/hideSidebar/)
    })

    test('P3 后端菜单动态路由：侧栏点开待办表格页', async ({ page }) => {
        await loginAs(page, 'test-token-pc')
        // 按 token 覆写列表数据，避免与其他 fixture 文件的同 key 合并互相干扰
        await overrideRoute('test-token-pc', 'GET', '/admin/toDo/list', {
            rows: [
                { id: 1, content: 'PC 端回归用例待办', state: '1', planStartTime: '2026-11-15 09:00:00', planEndTime: '2026-11-15 18:00:00', label: '回归测试' }
            ],
            total: 1
        })
        await page.goto('/index')
        await expect(page.locator('.sidebar-container').first()).toBeVisible({ timeout: 10000 })
        // 展开生活菜单组，点击待办
        await page.locator('.el-sub-menu__title, .el-submenu__title').filter({ hasText: '生活' }).first().click()
        await page.getByRole('menuitem', { name: '待办' }).click()
        await expect(page).toHaveURL(/\/px\/life\/todo\/?$/)
        // 现代分栏待办页渲染 mock 数据
        await expect(page.getByText('PC 端回归用例待办').first()).toBeVisible({ timeout: 10000 })
    })

    test('P4 TagsView 多标签打开与关闭', async ({ page }) => {
        await loginAs(page, 'test-token-pc')
        await page.goto('/index')
        await expect(page.locator('.tags-view-wrapper')).toBeVisible({ timeout: 10000 })
        await page.locator('.el-sub-menu__title, .el-submenu__title').filter({ hasText: '生活' }).first().click()
        await page.getByRole('menuitem', { name: '日记' }).click()
        await expect(page).toHaveURL(/\/px\/life\/diary\/?$/)
        // 至少两个标签
        const tags = page.locator('.tags-view-item')
        expect(await tags.count()).toBeGreaterThanOrEqual(2)
        // 关闭日记标签
        await tags.filter({ hasText: '日记' }).first().locator('.el-icon-close').click()
        await expect(page.locator('.tags-view-item').filter({ hasText: '日记' })).toHaveCount(0)
    })

    test('看板和列表共用待办详情，保存后刷新两处数据', async ({ page }) => {
        const token = 'test-token-pc-todo-detail'
        const summary = { id: 9101, content: '准备家庭旅行', status: false, kanbanStatus: 1, priority: 3 }
        let task = {
            ...summary,
            performer: '2',
            label: '生活',
            remark: '<p>订酒店和车票</p>',
            planEndTime: '2026-11-20 18:00:00'
        }
        let savedTask
        await loginAs(page, token)
        await page.route('**/dev-api/admin/toDo**', async route => {
            const request = route.request()
            const url = new URL(request.url())
            switch (url.pathname) {
                case '/dev-api/admin/toDo/kanban': {
                    const column = ['todo', 'doing', 'done'][task.kanbanStatus]
                    return route.fulfill({ json: { code: 200, data: { [column]: [task] } } })
                }
                case '/dev-api/admin/toDo/list': {
                    const rows = (url.searchParams.get('status') === '1') === task.status ? [task] : []
                    return route.fulfill({ json: { code: 200, rows, total: rows.length } })
                }
                case '/dev-api/admin/toDo/9101':
                    return route.fulfill({ json: { code: 200, data: task } })
                case '/dev-api/admin/toDo':
                    if (request.method() === 'PUT') {
                        savedTask = request.postDataJSON()
                        task = { ...task, ...savedTask }
                        return route.fulfill({ json: { code: 200 } })
                    }
                    break
            }
            return route.fallback()
        })

        await page.setViewportSize({ width: 1920, height: 900 })
        await page.goto('/px/life/todo')
        await page.getByRole('tab', { name: '看板视图' }).click()
        const card = page.getByRole('button', { name: /准备家庭旅行/ })
        await card.press('Enter')
        const detail = page.getByRole('region', { name: '待办详情' })
        const title = detail.getByRole('textbox', { name: '待办标题' })
        const reopen = detail.getByRole('button', { name: '返回看板' })
        await expect(reopen).toBeFocused()
        await expect(title).toHaveValue(summary.content)
        await expect(detail.getByText('分工与转派记录')).toBeVisible()
        await expect(detail.getByText('小美', { exact: true })).toBeVisible()
        await expect(detail.getByText('生活', { exact: true })).toBeVisible()
        await expect(detail.getByRole('button', { name: '设置提醒' })).toBeEnabled()
        await expect(detail.locator('.ql-editor')).toHaveText('订酒店和车票')
        await expect(detail.getByPlaceholder('结束日期')).toHaveValue('2026-11-20 18:00')
        await expect(detail.locator('.el-select').filter({ hasText: '高' })).toBeVisible()

        const board = page.locator('.kanban-board')
        const columns = board.locator('.kanban-column')
        for (const width of [1920, 1200]) {
            await page.setViewportSize({ width, height: 900 })
            await expect(columns).toHaveCount(3)
            await expect.poll(() => board.evaluate(el => el.scrollWidth - el.clientWidth)).toBe(0)
            await expect.poll(() => detail.evaluate(el => {
                const workspace = el.parentElement.parentElement
                const gap = parseFloat(getComputedStyle(workspace).columnGap)
                return el.getBoundingClientRect().width / (workspace.clientWidth - gap)
            })).toBeCloseTo(1 / 3, 2)
        }

        await reopen.click()
        await expect(card).toBeFocused()
        await expect(detail).toHaveCount(0)

        await card.click()
        await title.fill('准备家庭旅行和证件')
        await detail.getByRole('button', { name: '保存' }).click()
        await expect(page.getByRole('button', { name: /准备家庭旅行和证件/ })).toBeVisible()
        expect(savedTask).toMatchObject({
            id: task.id,
            content: '准备家庭旅行和证件',
            priority: 3,
            planStartTime: null,
            planEndTime: '2026-11-20 18:00:00'
        })
        expect(savedTask).not.toHaveProperty('status')
        expect(savedTask).not.toHaveProperty('kanbanStatus')
        expect(savedTask).not.toHaveProperty('performer')

        await page.getByRole('tab', { name: '待办列表' }).click()
        await page.getByText('准备家庭旅行和证件', { exact: true }).click()
        await expect(detail.getByRole('button', { name: '返回列表' })).toBeVisible()
        await expect(title).toHaveValue('准备家庭旅行和证件')
        await expect(detail.locator('.ql-editor')).toHaveText('订酒店和车票')
        await detail.getByRole('switch', { name: '待办完成状态' }).press('Enter')
        await detail.getByRole('button', { name: '保存' }).click()
        await expect(detail).toHaveCount(0)
        expect(savedTask).toMatchObject({ status: true, kanbanStatus: 2 })
        await page.getByRole('tab', { name: '看板视图' }).click()
        await expect(page.locator('[data-col="done"]').getByRole('button', { name: /准备家庭旅行和证件/ })).toBeVisible()
    })

    test('P5 快捷 dock 展开并打开功能弹窗', async ({ page }) => {
        await loginAs(page, 'test-token-pc')
        await page.goto('/index')
        const dock = page.locator('.navbar .right-menu > .quick-action-dock:has(+ .reminder-bell)')
        await expect(dock).toBeVisible({ timeout: 10000 })
        // hover 展开菜单
        await dock.hover()
        await expect(page.locator('.quick-action-menu')).toBeVisible()
        const items = page.locator('.quick-action-item')
        expect(await items.count()).toBeGreaterThanOrEqual(4)
        // 打开文件管理弹窗（dialog 80vw）
        await items.filter({ hasText: '文件管理' }).first().click()
        await expect(page.locator('.el-dialog').filter({ hasText: /文件/ }).first()).toBeVisible({ timeout: 12000 })
    })

    test('P6 明暗主题切换（data-theme 翻转）', async ({ page }) => {
        await loginAs(page, 'test-token-pc')
        await page.goto('/index')
        await expect(page.getByRole('main', { name: '生活工作台' })).toBeVisible({ timeout: 8000 })
        const before = await page.evaluate(() => document.documentElement.getAttribute('data-theme'))
        // Navbar 主题切换按钮
        await page.locator('.navbar .theme-toggle').click()
        await page.waitForTimeout(400)
        const after = await page.evaluate(() => document.documentElement.getAttribute('data-theme'))
        expect(after).not.toBe(before)
    })
})
