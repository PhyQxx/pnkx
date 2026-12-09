import { test, expect, skipUnlessProject } from './helpers/setup.mjs'
import { loginAs } from './helpers/mock.mjs'
import auth from '../mock-server/fixtures/auth.json' with { type: 'json' }

const viewport = { width: 1280, height: 720 }
const expiryDate = '2027-12-01'

async function mockList(page, path, createRow, { total = 24, array = false } = {}) {
    await page.route(url => url.pathname === `/dev-api${path}`, route => {
        const params = new URL(route.request().url()).searchParams
        const pageSize = Number(params.get('pageSize')) || total
        const start = ((Number(params.get('pageNum')) || 1) - 1) * pageSize
        const end = Math.min(start + pageSize, total)
        const rows = Array.from({ length: end - start }, (_, i) => createRow(start + i + 1))
        return route.fulfill({ json: array ? { code: 200, data: rows } : { code: 200, rows, total } })
    })
}

async function assertInnerScroll(page, region) {
    const main = page.locator('.app-main')
    await expect.poll(() => main.evaluate(el => el.scrollHeight - el.clientHeight)).toBeLessThanOrEqual(1)
    await expect.poll(() => region.evaluate(el => el.scrollHeight - el.clientHeight)).toBeGreaterThan(0)
    await region.hover()
    await page.mouse.wheel(0, 320)
    await expect.poll(() => region.evaluate(el => el.scrollTop)).toBeGreaterThan(0)
    expect(await main.evaluate(el => el.scrollTop)).toBe(0)
}

test.describe('桌面表格独立滚动', () => {
    test.beforeEach(skipUnlessProject('desktop'))
    test.beforeEach(async ({ page }) => {
        await page.setViewportSize(viewport)
        await loginAs(page, 'test-token-table-scroll')
        const routes = structuredClone(auth['GET /getRouters'].data)
        const life = routes.find(route => route.name === 'LifeMenu')
        life.children.push({
            path: 'life/reminder', name: 'Reminder', component: 'px/life/reminder/index', meta: { title: '提醒中心' }
        }, {
            path: 'life/wallpaper', name: 'Wallpaper', component: 'px/life/wallpaper/index', meta: { title: '壁纸管理' }
        })
        await page.route('**/getRouters', route => route.fulfill({ json: { code: 200, data: routes } }))
    })

    test('家庭库存滚动时表头和分页可见，翻页后表身归顶', async ({ page }) => {
        await mockList(page, '/admin/inventory/list', id => ({
            id, name: `库存物品 ${id}`, currentStock: 1, status: '0', expiryDate
        }))
        await page.goto('/px/life/inventory')
        const table = page.locator('.inventory-page .el-table')
        const body = table.locator('.el-table__body-wrapper .el-scrollbar__wrap')
        const header = table.getByRole('columnheader', { name: '物品' })
        const next = page.getByRole('button', { name: '下一页' })
        await expect(table.getByText('库存物品 1', { exact: true })).toBeInViewport()
        const headerTop = (await header.boundingBox()).y
        await assertInnerScroll(page, body)
        expect((await header.boundingBox()).y).toBe(headerTop)
        await expect(next).toBeInViewport({ ratio: 1 })
        await next.click()
        await expect(table.getByText('库存物品 11', { exact: true })).toBeInViewport()
        expect(await body.evaluate(el => el.scrollTop)).toBe(0)
    })

    test('礼物分组在同一清单区域滚动', async ({ page }) => {
        await mockList(page, '/giftIdea/list', id => ({
            id, name: `礼物 ${id}`, commemorationId: id, commemorationName: `纪念日 ${id}`, status: 'idea'
        }))
        await page.goto('/px/life/gift')
        const groups = page.getByRole('region', { name: '礼物清单' })
        await expect(groups.getByText('礼物 1', { exact: true })).toBeInViewport()
        await expect(groups.locator('.gift-group')).toHaveCount(10)
        await assertInnerScroll(page, groups)
        await expect(page.getByRole('button', { name: '下一页' })).toBeInViewport({ ratio: 1 })
        await page.getByRole('button', { name: '下一页' }).click()
        await expect(groups.getByText('礼物 11', { exact: true })).toBeInViewport()
        expect(await groups.evaluate(el => el.scrollTop)).toBe(0)
    })

    test('提醒配置和通知记录分别约束表格高度', async ({ page }) => {
        await mockList(page, '/reminder/list', id => ({ id, title: `提醒 ${id}`, enabled: 1 }))
        await mockList(page, '/reminder/notifications', id => ({ id, title: `通知 ${id}`, status: '0' }), { array: true })
        await page.goto('/px/life/reminder')
        const config = page.getByRole('tabpanel', { name: '提醒配置' })
        await expect(config.getByText('提醒 1', { exact: true })).toBeInViewport()
        await expect(config.getByRole('button', { name: '下一页' })).toBeInViewport({ ratio: 1 })
        await page.getByRole('tab', { name: '通知记录' }).click()
        const notifications = page.getByRole('tabpanel', { name: '通知记录' })
        await expect(notifications.getByText('通知 1', { exact: true })).toBeInViewport()
        await assertInnerScroll(page, notifications.locator('.el-table__body-wrapper .el-scrollbar__wrap'))
    })

    test('壁纸目录和表格在窄窗口内仍可操作', async ({ page }) => {
        await page.setViewportSize({ width: 900, height: 700 })
        await mockList(page, '/wallpaper/list', id => ({ id, name: `壁纸 ${id}`, status: '0' }))
        await mockList(page, '/wallpaper/folder/list', id => ({ id, name: `文件夹 ${id}`, parentId: 0 }), { array: true })
        await page.goto('/px/life/wallpaper')
        await expect(page.getByPlaceholder('搜索文件夹')).toBeInViewport()
        const table = page.locator('.wallpaper-table-panel .el-table')
        await expect(table.getByText('壁纸 1', { exact: true })).toBeInViewport()
        await assertInnerScroll(page, table.locator('.el-table__body-wrapper .el-scrollbar__wrap'))
        await expect(page.getByRole('button', { name: '下一页' })).toBeInViewport({ ratio: 1 })
    })
})
