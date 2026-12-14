import { readFileSync } from 'node:fs'
import { test, expect } from './helpers/setup.mjs'
import { loginAs, overrideRoute } from './helpers/mock.mjs'

const path = '/blog/statistics'
const fixture = 'test-token-blog-analytics'
const permission = '当前账号没有访问统计的权限。请联系管理员授权后重新登录。'

test('trend shows a single inline permission error, then shows actual values after a successful retry', async ({ page }) => {
    const routers = JSON.parse(readFileSync(new URL('../mock-server/fixtures/auth.json', import.meta.url)))['GET /getRouters']
    await overrideRoute(fixture, 'GET', '/getRouters', { code: 200, data: [...routers.data, {
        path: '/blog', component: 'Layout', name: 'TestBlogAnalytics', meta: { title: '博客管理' }, children: [
            { path: 'statistics', name: 'TestBlogStatistics', component: 'px/blog/statistics/index', meta: { title: '数据统计' } }
        ]
    }] })
    await overrideRoute(fixture, 'GET', '/admin/analytics/report', { code: 403, msg: '当前操作没有权限' })
    await loginAs(page, fixture)
    // Exercise both forms of 403: application envelope and HTTP status.
    let denied = true
    await page.route('**/admin/analytics/events?*', route => denied
        ? route.fulfill({ status: 403, json: { code: 403 } })
        : route.fulfill({ json: { code: 200, rows: [], total: 0 } }))
    await page.goto(path + '?force=pc')
    const trend = page.getByRole('region', { name: '每日趋势' })
    await page.getByRole('tab', { name: '访问趋势' }).click()
    await expect(page.getByText(permission, { exact: true })).toHaveCount(1)
    await expect(page.locator('.el-notification').filter({ hasText: '当前操作没有权限' })).toHaveCount(0)
    await expect(page.getByText('浏览量 PV', { exact: true })).toHaveCount(0)
    await expect(trend).toBeHidden()

    await overrideRoute(fixture, 'GET', '/admin/analytics/report', { code: 200, data: {
        summary: { pv: 23, uv: 5 }, pages: [], features: [],
        trend: [{ day: '2026-12-14', pv: 23, uv: 5, sessions: 7 }]
    } })
    denied = false
    await page.getByRole('button', { name: '查询', exact: true }).click()
    await expect(page.getByText(permission, { exact: true })).toHaveCount(0)
    await expect(trend.getByRole('cell', { name: '23' })).toBeVisible()
})
