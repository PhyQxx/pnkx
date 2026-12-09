import { test, expect, skipUnlessProject } from './helpers/setup.mjs'
import { loginAs, clearForceMode, overrideRoute, clearOverride, waitForRequest, clearRequests } from './helpers/mock.mjs'

/**
 * 家庭库存（family_inventory）与礼物准备（gift_plan）：M4-B 新增的两个生活域页面
 * 专属 token（V2 全关）：移动端 test-token-ig，PC 端 test-token-ig-pc。
 * 两个 project 由不同 worker 并行跑同一份文件，共用 token 时请求日志和覆写会互相串扰，所以按端拆开。
 * 移动端覆盖列表 / 新增 / 状态流转，PC 端覆盖分组与操作列。
 */
const IG = 'test-token-ig'
const PC = 'test-token-ig-pc'

const pad = n => String(n).padStart(2, '0')
const dateStr = d => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
const D = offset => {
    const d = new Date()
    d.setDate(d.getDate() + offset)
    return dateStr(d)
}

/** 用合成 TouchEvent 横向拖拽（vant SwipeCell 只监听 touch 事件） */
async function touchSwipe(page, locator, dx, dy = 0) {
    const box = await locator.boundingBox()
    const x = box.x + box.width / 2
    const y = box.y + box.height / 2
    await page.evaluate(({ x, y, dx, dy }) => {
        const target = document.elementFromPoint(x, y)
        const make = (type, cx, cy) => {
            const touch = new Touch({ identifier: 1, target, clientX: cx, clientY: cy })
            return new TouchEvent(type, {
                bubbles: true,
                cancelable: true,
                composed: true,
                touches: type === 'touchend' ? [] : [touch],
                targetTouches: [],
                changedTouches: [touch]
            })
        }
        target.dispatchEvent(make('touchstart', x, y))
        const steps = 6
        for (let i = 1; i <= steps; i++) {
            target.dispatchEvent(make('touchmove', x + (dx * i) / steps, y + (dy * i) / steps))
        }
        target.dispatchEvent(make('touchend', x + dx, y + dy))
    }, { x, y, dx, dy })
}

const INVENTORY_ROWS = [
    { id: 1, name: '牛奶', unit: '盒', category: '3', location: '1', currentStock: 1, lowStockThreshold: 2, status: '0', expiryDate: D(10), daysLeft: 10 },
    { id: 2, name: '面粉', unit: '袋', category: '1', location: '3', currentStock: 5, lowStockThreshold: 0, status: '0', expiryDate: null }
]
const GIFT_ROWS = [
    {
        id: 12, name: '羊绒围巾', recipient: '妈妈', commemorationId: 3, commemorationName: '妈妈生日',
        occurrenceDate: D(16), budgetAmount: 300, status: 'idea', remark: ''
    },
    { id: 13, name: '护手霜', recipient: '', commemorationId: null, commemorationName: null, occurrenceDate: D(40), budgetAmount: null, status: 'given' }
]

// 同 token 的请求日志跨用例持久，先清空避免 waitForRequest 命中上一条用例的请求
test.beforeEach(async () => {
    await clearRequests(IG)
    await clearRequests(PC)
})

test.describe('家庭库存', () => {
    const overrides = [
        ['GET', '/admin/inventory/overview'],
        ['GET', '/admin/inventory/list'],
        ['GET', '/system/dict/data/type/px_inventory_category'],
        ['GET', '/system/dict/data/type/px_inventory_location']
    ]
    test.afterEach(async () => {
        for (const [method, path] of overrides) await clearOverride(IG, method, path)
    })

    test.beforeEach(skipUnlessProject('mobile'))

    test.beforeEach(async () => {
        // mock 信封把 body 平铺到顶层：{data: …} 形态的接口要自己包一层 data
        await overrideRoute(IG, 'GET', '/admin/inventory/overview', {
            data: { totalCount: 3, expiring30Count: 1, expiredCount: 0, lowStockCount: 1 }
        })
        await overrideRoute(IG, 'GET', '/admin/inventory/list', { rows: INVENTORY_ROWS, total: 2 })
        await overrideRoute(IG, 'GET', '/system/dict/data/type/px_inventory_category', {
            data: [{ dictLabel: '食材', dictValue: '1' }, { dictLabel: '饮品', dictValue: '3' }]
        })
        await overrideRoute(IG, 'GET', '/system/dict/data/type/px_inventory_location', {
            data: [{ dictLabel: '冰箱', dictValue: '1' }, { dictLabel: '橱柜', dictValue: '3' }]
        })
    })

    test('M11 库存概览 + 临期与低库存标记 + 新增物品只登记档案', async ({ page }) => {
        await loginAs(page, IG)
        await clearForceMode(page)
        await page.goto('/m/inventory')

        // 概览：在管 3 / 30 天内到期 1 / 已过期 0 / 低库存 1
        const stats = page.locator('.m-stat-bar__value')
        await expect(stats.first()).toHaveText('3', { timeout: 15000 })
        await expect(stats).toHaveCount(4)
        await expect(stats.nth(1)).toHaveText('1')
        await expect(stats.nth(3)).toHaveText('1')

        // 列表：临期倒计时、低库存、字典标签显示名
        const milk = page.locator('.inventory__item', { hasText: '牛奶' })
        await expect(milk).toBeVisible({ timeout: 8000 })
        await expect(milk.locator('.inventory__item-expiry')).toHaveText('剩 10 天')
        await expect(milk.locator('.inventory__tag--low')).toHaveText('库存不足')
        await expect(milk.locator('.inventory__tag', { hasText: '冰箱' })).toBeVisible()
        await expect(milk.locator('.inventory__tag', { hasText: '饮品' })).toBeVisible()
        const flour = page.locator('.inventory__item', { hasText: '面粉' })
        await expect(flour.locator('.inventory__item-expiry')).toHaveText('长期')
        await expect(flour.locator('.inventory__item-foot')).toContainText('库存 5袋')

        // 新增：只登记档案，库存从 0 开始（填了数量也走流水）
        await page.locator('.m-fab').click()
        await expect(page).toHaveURL(/\/m\/inventory\/add$/)
        await page.getByPlaceholder('物品名称，如 牛奶').fill('鸡蛋')
        await page.getByPlaceholder('默认 0，可填小数，会记一条盘点流水').fill('6')
        const saved = waitForRequest(IG, r => r.method === 'POST' && r.path === '/admin/inventory')
        await page.locator('.m-sticky-actions .van-button', { hasText: '保存' }).click()
        const body = (await saved).body
        expect(body.name).toBe('鸡蛋')
        expect(body.currentStock).toBe(6)
        expect(body.lowStockThreshold).toBe(0)
        expect(body.expiryDate).toBeNull()
    })
})

test.describe('礼物准备', () => {
    test.beforeEach(skipUnlessProject('mobile'))

    test.afterEach(async () => {
        for (const path of ['/giftIdea/list', '/commemorationDay/list']) await clearOverride(IG, 'GET', path)
    })

    test('M12 礼物清单 + 状态筛选 + 新增想法 + 推进到「已定」', async ({ page }) => {
        await loginAs(page, IG)
        await clearForceMode(page)
        await overrideRoute(IG, 'GET', '/giftIdea/list', { rows: GIFT_ROWS, total: 2 })
        await overrideRoute(IG, 'GET', '/commemorationDay/list', {
            rows: [{ id: 3, name: '妈妈生日', date: '1990-12-20', repeat: true }]
        })
        await page.goto('/m/gift')

        // 概览基于已加载的想法：进行中 1 / 30 天内要送 1 / 预算合计 300
        const stats = page.locator('.m-stat-bar__value')
        await expect(stats.first()).toHaveText('1', { timeout: 15000 })
        await expect(stats).toHaveCount(3)
        await expect(stats.nth(0)).toHaveText('1')
        await expect(stats.nth(1)).toHaveText('1')
        await expect(stats.nth(2)).toHaveText('300')

        const scarf = page.locator('.gift__item', { hasText: '羊绒围巾' })
        await expect(scarf).toBeVisible({ timeout: 8000 })
        await expect(scarf.locator('.van-tag')).toHaveText('想法')
        await expect(scarf.locator('.gift__tag', { hasText: '送 妈妈' })).toBeVisible()
        await expect(scarf.locator('.gift__tag', { hasText: '妈妈生日' })).toBeVisible()
        await expect(scarf.locator('.gift__tag', { hasText: '预算 300 元' })).toBeVisible()
        await expect(scarf.locator('.gift__item-days')).toHaveText('还有 16 天')
        // 已送出的想法显示对应标签
        await expect(page.locator('.gift__item', { hasText: '护手霜' }).locator('.van-tag')).toHaveText('已送出')

        // 状态筛选：切换页签带 status 查询参数
        const filtered = waitForRequest(IG, r => r.method === 'GET' && r.path === '/giftIdea/list' && r.query?.status === 'decided')
        await page.locator('.van-tab', { hasText: '已定' }).click()
        await filtered

        // 新增：选了纪念日按下一次周年带出赠送日期
        await page.locator('.m-fab').click()
        const form = page.locator('.gift-form-popup .gift-form')
        await expect(form).toBeVisible()
        await form.getByPlaceholder('想送什么，如 羊绒围巾').fill('护手霜礼盒')
        await form.getByPlaceholder('妈妈 / 她 / 同事（可选）').fill('妈妈')
        await form.locator('.van-field', { hasText: '纪念日' }).click()
        await page.locator('.van-picker', { hasText: '关联纪念日' }).locator('.van-picker__confirm').click()
        await expect(form.getByPlaceholder('哪天送')).toHaveValue(/^\d{4}-12-20$/)
        const created = waitForRequest(IG, r => r.method === 'POST' && r.path === '/giftIdea')
        await form.locator('.gift-form__actions .van-button', { hasText: '保存' }).click()
        const body = (await created).body
        expect(body.name).toBe('护手霜礼盒')
        expect(body.recipient).toBe('妈妈')
        expect(body.commemorationId).toBe(3)
        // 妈妈生日是 12-20 的周年纪念日：带出的赠送日期一定落在 12-20
        expect(body.occurrenceDate).toMatch(/^\d{4}-12-20$/)
        expect(body.budgetAmount).toBeNull()

        // 推进一步：左滑出现「已定」，确认后只向后流转
        await touchSwipe(page, page.locator('.gift__item', { hasText: '羊绒围巾' }), -180)
        await expect(page.locator('.gift__swipe', { hasText: '已定' })).toBeVisible()
        const advanced = waitForRequest(IG, r => r.method === 'PUT' && r.path === '/giftIdea/12/status')
        await page.locator('.gift__swipe', { hasText: '已定' }).click()
        expect((await advanced).body).toEqual({ status: 'decided', bookkeepingRecordId: null })
    })
})

test.describe('家庭库存与礼物准备（PC）', () => {
    test.beforeEach(skipUnlessProject('desktop'))

    test.afterEach(async () => {
        for (const path of [
            '/admin/inventory/overview', '/admin/inventory/list', '/system/dict/data/type/px_inventory_category',
            '/system/dict/data/type/px_inventory_location', '/giftIdea/list', '/commemorationDay/list',
            '/bookkeeping/budget/status'
        ]) {
            await clearOverride(PC, 'GET', path)
        }
    })

    test('P7 库存页：概览卡片 + 表格 + 临期标记', async ({ page }) => {
        await loginAs(page, PC)
        // mock 信封把 body 平铺到顶层：{data: …} 形态的接口要自己包一层 data
        await overrideRoute(PC, 'GET', '/admin/inventory/overview', {
            data: { totalCount: 3, expiring30Count: 1, expiredCount: 0, lowStockCount: 1 }
        })
        await overrideRoute(PC, 'GET', '/admin/inventory/list', { rows: INVENTORY_ROWS, total: 2 })
        await overrideRoute(PC, 'GET', '/system/dict/data/type/px_inventory_category', {
            data: [{ dictLabel: '食材', dictValue: '1' }, { dictLabel: '饮品', dictValue: '3' }]
        })
        await overrideRoute(PC, 'GET', '/system/dict/data/type/px_inventory_location', {
            data: [{ dictLabel: '冰箱', dictValue: '1' }, { dictLabel: '橱柜', dictValue: '3' }]
        })
        await page.goto('/px/life/inventory')

        const cards = page.locator('.overview-card')
        await expect(cards.first().locator('.overview-card__value')).toHaveText('3', { timeout: 15000 })
        await expect(cards).toHaveCount(4)
        await expect(cards.nth(1).locator('.overview-card__value')).toHaveText('1')
        await expect(cards.nth(1).locator('.overview-card__value')).toHaveText('1')
        await expect(page.locator('.item-name', { hasText: '牛奶' })).toBeVisible()
        await expect(page.locator('.status-pill', { hasText: '剩10天' })).toBeVisible()
        await expect(page.locator('.stock-num--low')).toContainText('1盒')
        await expect(page.locator('.status-pill--neutral')).toHaveText('长期有效')
    })

    test('P8 礼物页：按纪念日分组 + 状态推进一步 + 新增想法', async ({ page }) => {
        await loginAs(page, PC)
        await overrideRoute(PC, 'GET', '/giftIdea/list', { rows: GIFT_ROWS, total: 2 })
        await overrideRoute(PC, 'GET', '/commemorationDay/list', {
            rows: [{ id: 3, name: '妈妈生日', date: '1990-12-20', repeat: true }]
        })
        await overrideRoute(PC, 'GET', '/bookkeeping/budget/status', {
            data: [{ typeId: 0, typeName: '总预算', amount: 5000, used: 3800, remaining: 1200, percent: 76, exceeded: false }]
        })
        await page.goto('/px/life/gift')

        // 概览：进行中 1 / 30 天内要送 1 / 预算合计 300 / 本月预算剩余 1200
        const cards = page.locator('.overview-card')
        await expect(cards.first().locator('.overview-card__value')).toHaveText('1', { timeout: 15000 })
        await expect(cards).toHaveCount(4)
        await expect(cards.nth(1).locator('.overview-card__value')).toHaveText('1')
        await expect(cards.nth(1).locator('.overview-card__value')).toHaveText('1')
        await expect(cards.nth(2).locator('.overview-card__value')).toHaveText('300')
        await expect(cards.nth(3).locator('.overview-card__value')).toHaveText('1200')

        // 按纪念日分组：有关联的「妈妈生日」在前，未关联的在后
        const groups = page.locator('.gift-group')
        await expect(groups).toHaveCount(2)
        await expect(groups.nth(0).locator('.gift-group__name')).toHaveText('妈妈生日')
        await expect(groups.nth(0).locator('.gift-group__meta').first()).toContainText('还有 16 天')
        await expect(groups.nth(0).locator('.gift-group__meta', { hasText: '预算合计' })).toHaveText('预算合计 300 元')
        await expect(groups.nth(1).locator('.gift-group__name')).toHaveText('未关联纪念日')
        const scarf = page.locator('.el-table__row', { hasText: '羊绒围巾' })
        await expect(scarf.locator('.el-tag')).toHaveText('想法')
        await expect(scarf).toContainText('妈妈')

        // 状态推进一步：想法 → 已定
        const advanced = waitForRequest(PC, r => r.method === 'PUT' && r.path === '/giftIdea/12/status')
        await scarf.getByRole('button', { name: '已定' }).click()
        expect((await advanced).body).toEqual({ status: 'decided', bookkeepingRecordId: null })

        // 关联了纪念日的想法才有「筹备」按钮
        await expect(scarf.getByRole('button', { name: '筹备' })).toBeVisible()
        await expect(page.locator('.el-table__row', { hasText: '护手霜' }).getByRole('button', { name: '筹备' })).toHaveCount(0)

        // 新增
        await page.getByRole('button', { name: '新增礼物想法' }).first().click()
        const dialog = page.locator('.el-dialog', { hasText: '新增礼物想法' })
        await expect(dialog).toBeVisible()
        await dialog.getByPlaceholder('想送什么，如 羊绒围巾').fill('护手霜礼盒')
        await dialog.getByPlaceholder('哪天送').fill('2026-12-25')
        await dialog.getByPlaceholder('哪天送').press('Enter')
        await page.locator('.el-dialog__footer').getByRole('button', { name: '保存' }).click()
        const created = await waitForRequest(PC, r => r.method === 'POST' && r.path === '/giftIdea')
        expect(created.body.name).toBe('护手霜礼盒')
        expect(created.body.occurrenceDate).toBe('2026-12-25')
        expect(created.body.budgetAmount).toBeNull()
    })
})
