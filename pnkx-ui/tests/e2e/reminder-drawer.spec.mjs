import { test, expect, skipUnlessProject } from './helpers/setup.mjs'
import { loginAs, clearForceMode } from './helpers/mock.mjs'

const notifications = Array.from({ length: 10 }, (_, i) => ({
    id: i + 1, sourceType: 'todo', sourceId: i + 1,
    title: '👉 叮咚！待办超时提醒：广电计量ELN内存泄露',
    content: '您的待办《广电计量ELN内存泄露》已超时7天7小时，请及时处理~',
    sendTime: '2026-12-08 07:00:00', channel: i % 2 ? 'email' : 'websocket',
    status: i < 3 ? '0' : '2'
}))

test.describe('提醒中心抽屉', () => {
    test.beforeEach(skipUnlessProject('desktop'))
    test.beforeEach(async ({ page }) => {
        await loginAs(page, 'test-token-reminder-drawer')
        await clearForceMode(page)
    })

    test('卡片行高独立于导航、列表独立滚动、全部已读与键盘关闭', async ({ page }, testInfo) => {
        let read = false
        await page.route('**/dev-api/reminder/**', route => {
            const path = new URL(route.request().url()).pathname
            if (path.endsWith('/unread/count')) return route.fulfill({ json: { code: 200, data: read ? 0 : 3 } })
            if (path.endsWith('/notifications/read')) {
                read = true
                return route.fulfill({ json: { code: 200 } })
            }
            if (path.endsWith('/notifications')) return route.fulfill({ json: { code: 200, data: notifications } })
            if (path.endsWith('/list')) return route.fulfill({ json: { code: 200, rows: [{ id: 1, sourceType: 'todo', remindTime: '2026-12-10 09:00:00', leadMinutes: 30, enabled: true }] } })
            return route.continue()
        })
        await page.goto('/index?force=pc')
        await page.getByRole('button', { name: '提醒中心', exact: true }).click()
        const drawer = page.locator('.reminder-center-drawer')
        await expect(drawer.locator('.notification-item')).toHaveCount(10)
        await expect(drawer.locator('.unread-dot')).toHaveCount(3)
        await expect(drawer.locator('.noti-title').first()).toHaveCSS('line-height', '22.4px')
        await expect.poll(async () => Math.round((await drawer.boundingBox()).x)).toBe(820)
        expect((await drawer.boundingBox()).width).toBe(460)
        const header = await drawer.locator('.drawer-header').boundingBox()
        await drawer.locator('.notification-panel .panel-list').evaluate(el => { el.scrollTop = el.scrollHeight })
        expect((await drawer.locator('.drawer-header').boundingBox()).y).toBe(header.y)
        await drawer.locator('.notification-panel .panel-list').evaluate(el => { el.scrollTop = 0 })
        await page.screenshot({ path: testInfo.outputPath('reminder-desktop.png') })
        await drawer.getByRole('button', { name: '全部已读' }).click()
        await expect(drawer.locator('.unread-dot')).toHaveCount(0)
        await expect(drawer.getByRole('button', { name: '全部已读' })).toBeDisabled()
        await drawer.getByRole('tab', { name: '提醒规则' }).click()
        await expect(drawer.locator('.rule-item')).toHaveCount(1)
        await page.screenshot({ path: testInfo.outputPath('reminder-rules.png') })
        await page.setViewportSize({ width: 390, height: 844 })
        await expect(drawer).toBeVisible()
        await expect.poll(async () => (await drawer.boundingBox()).width).toBe(390)
        expect(await drawer.evaluate(el => el.scrollWidth > el.clientWidth)).toBe(false)
        await page.screenshot({ path: testInfo.outputPath('reminder-narrow.png') })
        await drawer.getByRole('button', { name: '关闭提醒中心' }).focus()
        await page.keyboard.press('Enter')
        await expect(drawer).not.toBeVisible()
    })

    test('加载失败可重试，空列表提示可见', async ({ page }) => {
        let fail = true
        await page.route('**/dev-api/reminder/notifications', route => route.fulfill({
            json: fail ? { code: 500, msg: '加载失败' } : { code: 200, data: [] }
        }))
        await page.goto('/index?force=pc')
        await page.getByRole('button', { name: '提醒中心', exact: true }).click()
        const drawer = page.locator('.reminder-center-drawer')
        await expect(drawer.getByText('提醒暂时加载失败')).toBeVisible()
        fail = false
        await drawer.getByRole('button', { name: '重新加载' }).click()
        await expect(drawer.getByText('暂无提醒', { exact: true })).toBeVisible()
        await page.keyboard.press('Escape')
        await expect(drawer).not.toBeVisible()
    })
})
