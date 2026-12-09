import { test, expect, skipUnlessProject } from './helpers/setup.mjs'
import { loginAs, overrideRoute } from './helpers/mock.mjs'
import auth from '../mock-server/fixtures/auth.json' with { type: 'json' }

const baseline = process.env.PNKX_INTERACTION_BASELINE === '1'
const token = 'mock-interaction-batch1'
const category = [{ dictLabel: '测试分类', dictValue: 'tech' }]
const sizes = { pc: { width: 1440, height: 900 }, narrow: { width: 768, height: 900 } }
const articlePath = '/admin/article/listArticleNotContent'
const messagePath = '/admin/message/getMessageExamine'
const article = { id: 501, createBy: '1', title: '样本文章', open: '1', state: '1', type: 'tech',
    richText: '原文章内容', tag: '测试标签', remark: '原备注' }
const message = { id: 705, articleId: 501, articleTitle: '样本文章', authorName: '样本访客',
    content: '样本留言正文', messageBoard: '0', state: '0' }
const labelRoutes = [
    ['/admin/article/getLabelList', 'POST', ['测试标签']],
    ['/system/dict/data/type/px_article_type', 'GET', category],
    ['/system/dict/data/typeByLogin/px_article_type', 'GET', category],
    ['/system/dict/data/type/px_message_type', 'GET', [{ dictLabel: '文章', dictValue: '0' }]],
    ['/system/dict/data/type/px_message_status', 'GET', [{ dictLabel: '待查阅', dictValue: '0' }, { dictLabel: '已查阅', dictValue: '1' }]],
    ['/system/dict/data/type/px_album_name', 'GET', []]
]
const menu = (path, name, component) => ({ path, name, component, meta: { title: name } })
const menuGroup = (path, name, children) => ({ ...menu(path, name, 'Layout'), children })

function intercept(page, path, handler) {
    return page.route(url => url.pathname === '/dev-api' + path, handler)
}

async function snapshot(page, testInfo, label, selectors) {
    const pcShell = page.locator('.app-wrapper')
    if (await pcShell.count()) {
        await expect(pcShell).toHaveClass(/hideSidebar/)
    }
    await page.screenshot({ path: testInfo.outputPath(label + '.png'), animations: 'disabled' })
    const geometry = await page.evaluate(targets => ({
        viewport: innerWidth,
        documentWidth: document.documentElement.scrollWidth,
        elements: Object.fromEntries(targets.map(selector => {
            const element = document.querySelector(selector)
            if (!element) return [selector, null]
            const box = element.getBoundingClientRect()
            return [selector, { left: Math.round(box.left), right: Math.round(box.right),
                height: Math.round(box.height), scrollWidth: element.scrollWidth }]
        }))
    }), selectors)
    console.log(label, JSON.stringify(geometry))
    expect(geometry.viewport).toBe(768)
}

test.beforeEach(skipUnlessProject('desktop'))
test.beforeEach(async ({ page }) => {
    test.setTimeout(70_000)
    if (baseline) page.allowPageErrors()
    await page.setViewportSize(sizes.pc)
    await loginAs(page, token)
    await overrideRoute(token, 'GET', '/getRouters', { data: [
        ...auth['GET /getRouters'].data,
        menuGroup('/blog', 'Blog', [
            menu('articlemanager', 'Articlemanager', 'px/blog/article/index'),
            menu('articleedit', 'ArticleEdit', 'px/blog/article/edit/index'),
            menu('message', 'Message', 'px/blog/message/index')
        ]),
        menuGroup('/mytool', 'Bookkeeping', [
            menu('bookkeeping', 'BookkeepingRecord', 'px/life/bookkeeping/record')
        ])
    ] })
    for (const [path, method, data] of labelRoutes) {
        await overrideRoute(token, method, path, { data })
    }
})

for (const editing of [false, true]) {
    test(`A01 ${editing ? '编辑' : '新建'}发布失败、重置、重试`, async ({ page }, testInfo) => {
        const bodies = []
        await overrideRoute(token, 'GET', '/admin/article/501', { data: article })
        await overrideRoute(token, 'GET', articlePath, { rows: [article], total: 1 })
        await intercept(page, '/admin/article', async route => {
            bodies.push({ method: route.request().method(), body: route.request().postDataJSON() })
            if (bodies.length === 1) await route.abort('failed')
            else await route.fulfill({ json: { code: 200, data: 501 } })
        })
        const href = '/blog/articleedit' + (editing ? '?id=501' : '')
        await page.goto(href)
        const title = page.getByPlaceholder('请输入文章标题')
        const editor = page.locator('.CodeMirror').first()
        const reset = page.getByRole('button', { name: '重 置' })
        const publish = page.getByRole('button', { name: '发 布' })
        async function waitForLoadedArticle() {
            await expect(title).toHaveValue(article.title)
            await expect.poll(() => editor.evaluate(node => node.CodeMirror.getValue())).toBe(article.richText)
        }
        if (editing) await waitForLoadedArticle()
        const select = name => page.locator('.el-select').filter({ has: page.getByRole('combobox', { name }) })
        async function choose(name, option) {
            await select(name).click()
            await page.getByRole('option', { name: option, exact: true }).dispatchEvent('click')
        }

        async function fill(needsSelect) {
            await title.fill('交互自测标题')
            const remark = page.getByPlaceholder('请输入内容', { exact: true })
            await remark.fill('交互自测备注')
            await expect(remark).toHaveValue('交互自测备注')
            if (needsSelect) {
                await choose('文章分类', '测试分类')
                await choose('文章状态', '公开')
                await choose('文章标签', '测试标签')
                await title.click()
            }
            await editor.evaluate(node => {
                node.CodeMirror.setValue('自测正文')
                node.CodeMirror.replaceRange('可重试', { line: 0, ch: 4 })
                node.CodeMirror.setSelection({ line: 0, ch: 0 }, { line: 0, ch: 2 })
                node.dataset.selfTest = 'same-instance'
            })
        }

        await fill(!editing)
        await reset.click()
        if (baseline) {
            await expect(page.getByRole('dialog', { name: '重置文章' })).toHaveCount(0)
            await expect(title).toHaveValue('')
            // 基线的直接清空也会删除编辑 ID，重开路由后独立验证失败。
            await page.reload()
            if (editing) await waitForLoadedArticle()
        } else {
            await page.evaluate(() => localStorage.setItem('articleForm', JSON.stringify({ title: '本地草稿' })))
            await page.getByRole('button', { name: '取消', exact: true }).click()
            await expect(title).toHaveValue('交互自测标题')
            expect(await editor.evaluate(node => node.CodeMirror.getValue())).toBe('自测正文可重试')
            expect(await page.evaluate(() => JSON.parse(localStorage.getItem('articleForm')).title)).toBe('本地草稿')
            await reset.click()
            await page.getByRole('button', { name: '清空', exact: true }).click()
            await expect(title).toHaveValue('')
            await expect.poll(() => editor.evaluate(node => node.CodeMirror.getValue())).toBe('')
            expect(await page.evaluate(() => localStorage.getItem('articleForm'))).toBeNull()
        }

        await fill(!baseline || !editing)
        await publish.click()
        await expect.poll(() => bodies.length).toBe(1)
        expect(bodies[0].method).toBe(editing ? 'PUT' : 'POST')
        if (editing) expect(bodies[0].body.id).toBe(501)
        expect(bodies[0].body).toMatchObject({ title: '交互自测标题', richText: '自测正文可重试',
            remark: '交互自测备注', tag: '测试标签', state: '1' })
        await expect(page.getByText('后端接口连接异常')).toBeVisible()
        if (baseline) {
            await expect(page.locator('.edit-page > .el-loading-mask')).toBeVisible()
            await expect(editor).toHaveCount(0)
            expect(bodies).toHaveLength(1)
        } else {
            await expect(page.getByText('发布失败，内容已保留')).toBeVisible()
            await expect(page.locator('.edit-page > .el-loading-mask')).toBeHidden()
            await expect(title).toHaveValue('交互自测标题')
            await expect(page.getByPlaceholder('请输入内容', { exact: true })).toHaveValue('交互自测备注')
            expect(await editor.evaluate(node => ({
                instance: node.dataset.selfTest, value: node.CodeMirror.getValue(),
                selection: node.CodeMirror.getSelection(), undo: node.CodeMirror.historySize().undo
            }))).toMatchObject({ instance: 'same-instance', value: '自测正文可重试', selection: '自测' })
            expect(await editor.evaluate(node => node.CodeMirror.historySize().undo)).toBeGreaterThan(0)
        }
        await page.setViewportSize(sizes.narrow)
        await snapshot(page, testInfo, 'article-editor-' + editing, ['.edit-page', '.edit-page .button', '.article-content'])
        if (!baseline) {
            await page.setViewportSize(sizes.pc)
            await publish.click()
            await expect(page).toHaveURL(/\/blog\/articlemanager$/)
            expect(bodies[1]).toEqual(bodies[0])
        }
    })
}

for (const comments of [false, true]) {
    test(`A02 ${comments ? '留言审核' : '文章列表'}网络失败、403 和分页`, async ({ page }, testInfo) => {
        const queries = []
        let condition = 'ok'
        const path = comments ? messagePath : articlePath
        const row = comments ? message : article
        await intercept(page, path, async route => {
            queries.push(Object.fromEntries(new URL(route.request().url()).searchParams))
            if (condition === 'network') await route.abort('failed')
            else if (condition === 'forbidden') await route.fulfill(comments
                ? { status: 403, json: { msg: '模拟权限已撤回' } }
                : { json: { code: 403, msg: '模拟权限已撤回' } })
            else await route.fulfill({ json: { code: 200, rows: condition === 'empty' ? [] : [row],
                total: condition === 'empty' ? 0 : 40 } })
        })
        await page.goto(comments ? '/blog/message' : '/blog/articlemanager')
        const name = comments ? '样本留言正文' : '样本文章'
        const filter = page.getByPlaceholder(comments ? '请输入留言人名称' : '请输入关键字')
        const table = page.locator('.table-main-area')
        const retry = page.getByRole('button', { name: '重试', exact: true })
        await expect(table.getByText(name, { exact: true })).toBeVisible()
        await filter.fill('保留筛选')
        await page.getByRole('button', { name: '搜索', exact: true }).click()
        await expect.poll(() => queries.length).toBe(2)
        await page.locator('.el-pager').getByText('2', { exact: true }).click()
        await expect.poll(() => queries.at(-1).pageNum).toBe('2')
        await expect(table.locator('.el-loading-mask')).toHaveCount(0)

        condition = 'network'
        await page.locator('.el-pager').getByText('3', { exact: true }).click()
        await expect(page.getByText('后端接口连接异常')).toBeVisible()
        await expect(filter).toHaveValue('保留筛选')
        await expect(table.getByText(name, { exact: true })).toBeVisible()
        expect(queries.at(-1)).toMatchObject({ pageNum: '3', pageSize: '10',
            [comments ? 'authorName' : 'searchValue']: '保留筛选' })
        if (baseline) {
            await expect(table.locator('.el-loading-mask').last()).toBeVisible()
            await expect(retry).toHaveCount(0)
        } else {
            await expect(retry).toBeEnabled()
            await expect(table.locator('.el-loading-mask')).toHaveCount(0)
            const failedQuery = queries.at(-1)
            condition = 'forbidden'
            await retry.click()
            await expect(page.getByText(comments ? '没有权限查看留言列表' : '没有权限查看文章列表')).toBeVisible()
            expect(queries.at(-1)).toEqual(failedQuery)
            await expect(table.getByText(name, { exact: true })).toBeVisible()
            await expect(table.locator('.el-loading-mask')).toHaveCount(0)
            if (comments) await expect(table.getByRole('button', { name: '查阅' })).toBeDisabled()
            else await expect(table.getByRole('button', { name: '修改' })).toHaveCount(0)
            await expect(page.locator('.el-pager .is-active')).toHaveText('3')
            condition = 'ok'
            await retry.click()
            await expect(retry).toHaveCount(0)
            expect(queries.at(-1)).toEqual(failedQuery)
        }

        await page.setViewportSize(sizes.narrow)
        await snapshot(page, testInfo, comments ? 'message-list' : 'article-list', [
            '.app-container .el-form', '.table-main-area', '.pagination-container'
        ])
        if (baseline) {
            condition = 'forbidden'
            await page.reload()
            await expect(table.locator('.el-loading-mask').last()).toBeVisible()
            await expect(page.getByText(comments ? '系统接口403异常' : '当前操作没有权限')).toBeVisible()
            await expect(retry).toHaveCount(0)
        } else {
            await page.setViewportSize(sizes.pc)
            if (comments) {
                const requests = []
                await intercept(page, '/admin/message/updateMessage', async route => {
                    requests.push(route.request().postDataJSON())
                    if (requests.length === 1) await route.fulfill({ json: { code: 403 } })
                    else {
                        row.state = '1'
                        await route.fulfill({ json: { code: 200 } })
                    }
                })
                for (let attempt = 0; attempt < 2; attempt++) {
                    await table.getByRole('button', { name: '查阅' }).click()
                    await expect(page.getByText('确认将样本访客的留言标为已查阅？')).toBeVisible()
                    await page.getByRole('button', { name: '确定', exact: true }).click()
                    if (attempt === 0) {
                        await expect(page.getByText('没有权限查阅这条留言')).toBeVisible()
                        await expect(table.getByText('待查阅', { exact: true })).toBeVisible()
                    }
                }
                await expect(table.getByText('已查阅', { exact: true })).toBeVisible()
                expect(requests).toEqual([{ id: 705, state: '1' }, { id: 705, state: '1' }])
                await expect(filter).toHaveValue('保留筛选')
                await expect(page.locator('.el-pager .is-active')).toHaveText('3')
            }
            condition = 'empty'
            await page.getByRole('button', { name: '搜索', exact: true }).click()
            await expect(table.getByText('暂无数据')).toBeVisible()
            await expect(retry).toHaveCount(0)
            condition = 'forbidden'
            await page.reload()
            await expect(retry).toBeEnabled()
            await expect(table.getByText('暂无数据')).toHaveCount(0)
            condition = 'ok'
            await retry.click()
            await expect(table.getByText(name, { exact: true })).toBeVisible()
        }
    })
}

const samples = [
    { id: 801, money: 120.5, typeObject: { typeDifference: '0', typeName: '薪资', id: 31 }, remark: '收入样本' },
    { id: 802, money: 42, typeObject: { typeDifference: '1', typeName: '午餐', id: 12 }, remark: '支出样本' },
    { id: 803, money: 0, typeObject: { typeDifference: '1', typeName: '午餐', id: 12 }, remark: '零金额样本' },
    { id: 804, money: 75, typeObject: null, otherAccount: 72, remark: '转账样本',
        otherAccountObject: { accountName: '储蓄账户' } }
].map(row => ({ payTime: '2026-12-07 12:00:00', account: 71,
    accountObject: { accountName: '日常账户' }, ...row }))
const amountText = ['＋¥120.50', '−¥42.00', '¥0.00', '¥75.00']
const themeColors = {
    light: ['rgb(22, 101, 52)', 'rgb(185, 28, 28)', 'rgb(82, 97, 118)'],
    dark: ['rgb(98, 212, 154)', 'rgb(255, 143, 150)', 'rgb(168, 181, 199)']
}

async function setupMoney(page, theme, mobile) {
    await page.addInitScript(({ theme, mobile }) => {
        localStorage.setItem('App-Theme', theme)
        localStorage.setItem('pnkx-force-mode', mobile ? 'mobile' : 'pc')
        localStorage.setItem('pnkx-home-view', 'classic')
    }, { theme, mobile })
    await overrideRoute(token, 'GET', '/bookkeeping/record/list', { rows: samples, total: 4, msg: '120.5,42' })
    for (const sample of samples) {
        await overrideRoute(token, 'GET', '/bookkeeping/record/' + sample.id, { data: sample })
    }
    await overrideRoute(token, 'POST', '/bookkeeping/statistics/getAssetsStatistics', { data: [] })
    await overrideRoute(token, 'POST', '/bookkeeping/statistics/getLineChart', {
        data: [{ date: '12-07', inflowMoney: 120.5, flowOutMoney: 42 }]
    })
}

async function assertAmount(locator, text, color) {
    await expect(locator).toHaveText(text)
    if (color) await expect(locator).toHaveCSS('color', color)
}

for (const theme of ['light', 'dark']) {
    test(`A05 PC ${theme} 首页、账单详情和统计`, async ({ page }, testInfo) => {
        const [income, expense, neutral] = themeColors[theme]
        await setupMoney(page, theme, false)
        await page.goto('/index')
        await expect(page.locator('html')).toHaveAttribute('data-theme', theme)
        await expect(page.locator('.bill-card, [data-card="bill"]')).toBeVisible()
        const anchor = page.locator('[data-card="bill"]')
        const anchorLayout = await anchor.count() > 0
        if (anchorLayout) {
            await expect(anchor.locator('.wb-totals dt')).toHaveText(['收入', '支出'])
            await assertAmount(anchor.locator('.wb-totals .wb-amount-income'), amountText[0], income)
            await assertAmount(anchor.locator('.wb-totals .wb-amount-expense'), amountText[1], expense)
            await expect(anchor.locator('li')).toHaveCount(3)
            for (const [index, text] of amountText.slice(0, 3).entries()) {
                await assertAmount(anchor.locator('li .wb-money').nth(index), text, [income, expense, neutral][index])
            }
            // 第四笔在摘要之外。让旧格式转账成为最新一笔，再验证中性色和账户方向。
            const transfer = { ...samples[3], payTime: '2026-12-07 13:00:00' }
            await overrideRoute(token, 'GET', '/bookkeeping/record/list', { rows: [...samples.slice(0, 3), transfer], total: 4, msg: '120.5,42' })
            await page.reload()
            const transferRow = anchor.locator('li').first()
            await assertAmount(transferRow.locator('.wb-money'), amountText[3], neutral)
            await expect(transferRow).toContainText('日常账户 → 储蓄账户')
        } else {
            const card = page.locator('.bill-card')
            await expect(card.locator('.stat-badge')).toHaveCount(2)
            if (baseline) {
                await assertAmount(card.locator('.stat-badge.income'), '120.50', 'rgb(241, 82, 58)')
                await assertAmount(card.locator('.stat-badge.expense'), '42.00', 'rgb(20, 186, 137)')
            } else {
                await expect(card.locator('.stat-badge').first()).toContainText('收入')
                await expect(card.locator('.stat-badge').last()).toContainText('支出')
                await assertAmount(card.locator('.stat-badge .income'), amountText[0], income)
                await assertAmount(card.locator('.stat-badge .expense'), amountText[1], expense)
            }
            for (const [index, sample] of samples.entries()) {
                const row = card.getByRole('row').filter({ hasText: sample.remark })
                if (!await row.count()) await card.getByRole('button', { name: '›' }).click()
                const cell = row.getByRole('cell').nth(1)
                if (baseline) {
                    await assertAmount(cell, String(sample.money))
                } else {
                    await assertAmount(cell.locator('.bookkeeping-amount'), amountText[index], [income, expense, neutral, neutral][index])
                    await expect(row.getByRole('cell').nth(4)).toHaveText(['收入', '支出', '支出', '转账'][index])
                }
            }
        }
        await page.setViewportSize(sizes.narrow)
        await snapshot(page, testInfo, 'pc-home-' + theme, anchorLayout ?
            ['.wb-grid', '[data-card="bill"]', '[data-card="bill"] .wb-card-heading'] :
            ['.dashboard-left', '.bill-card', '.bill-card .card-header'])
        await page.goto('/mytool/bookkeeping')
        await expect(page.locator('.record-card')).toHaveCount(4)
        for (const [index, sample] of samples.entries()) {
            const backBtn = page.locator('.bookkeeping-record-container .back-list-btn')
            if (await backBtn.isVisible()) {
                await backBtn.click()
            }
            await page.locator('.record-card').filter({ hasText: sample.remark }).click()
            if (baseline) {
                await expect(page.locator('.detail-amount')).toContainText(['+120.5', '-42', '-0', '-75'][index])
            } else {
                await assertAmount(page.locator('.detail-amount .bookkeeping-amount'), amountText[index],
                    [income, expense, neutral, neutral][index])
                await expect(page.locator('.detail-type-badge')).toHaveText(['收入', '支出', '支出', '转账'][index])
            }
        }
        await snapshot(page, testInfo, 'pc-detail-' + theme, ['.bookkeeping-record-container', '.detail-header', '.detail-amount'])
        await page.getByRole('tab', { name: '图表统计' }).click()
        const stats = page.locator('.stats-summary-card')
        await assertAmount(stats.locator('.summary-item.income .summary-value'), baseline ? '120.50元' : amountText[0],
            baseline ? 'rgb(20, 186, 137)' : income)
        await assertAmount(stats.locator('.summary-item.expenditure .summary-value'), baseline ? '42.00元' : amountText[1],
            baseline ? 'rgb(241, 82, 58)' : expense)
        await snapshot(page, testInfo, 'pc-statistics-' + theme, ['.bookkeeping-statistics-container', '.stats-summary-card'])
        await overrideRoute(token, 'POST', '/bookkeeping/statistics/getLineChart',
            { data: [{ date: '11-07', inflowMoney: 0, flowOutMoney: 0 }] })
        await page.locator('.stats-card').filter({ has: page.getByRole('heading', { name: '收支趋势' }) })
            .locator('.month-nav .nav-btn').first().click()
        await assertAmount(stats.locator('.summary-item.income .summary-value'), baseline ? '0.00元' : '¥0.00',
            baseline ? 'rgb(20, 186, 137)' : neutral)
    })

    test(`A05 移动 Web ${theme} 首页、账单详情和统计`, async ({ page }, testInfo) => {
        const [income, expense, neutral] = themeColors[theme]
        await setupMoney(page, theme, true)
        await page.setViewportSize({ width: 390, height: 844 })
        await page.goto('/m/home')
        await expect(page.locator('html')).toHaveAttribute('data-theme', theme)
        const rows = page.locator('.home-bill .record-day')
        await expect(rows).toHaveCount(4)
        for (const [index, sample] of samples.entries()) {
            const row = rows.filter({ hasText: sample.remark })
            await assertAmount(row.locator('.record-day__money'), baseline ? sample.money.toFixed(2) : amountText[index],
                baseline ? undefined : [income, expense, neutral, neutral][index])
            if (!baseline && index === 3) await expect(row).toContainText('转账 日常账户')
        }
        await page.setViewportSize(sizes.narrow)
        await page.locator('.home-bill').scrollIntoViewIfNeeded()
        await snapshot(page, testInfo, 'mobile-home-' + theme, ['.home-bill', '.home-bill .record-day'])
        for (const [index, sample] of samples.entries()) {
            await page.goto('/m/bookkeeping/record-add?recordId=' + sample.id)
            await assertAmount(page.locator('.add-record__amount-value'), baseline ? sample.money.toFixed(2) : amountText[index],
                baseline ? undefined : [income, expense, neutral, neutral][index])
            if (index === 3) await expect(page.locator('.add-record__tab-item.active')).toHaveText('转账')
        }
        await snapshot(page, testInfo, 'mobile-detail-' + theme, ['.add-record', '.add-record__amount-display'])
        await page.goto('/m/bookkeeping/statistics')
        const summary = page.locator('.stat-header__value')
        await assertAmount(summary.first(), baseline ? '120.50' : amountText[0], baseline ? 'rgb(255, 255, 255)' : income)
        await assertAmount(summary.last(), baseline ? '42.00' : amountText[1], baseline ? 'rgb(255, 255, 255)' : expense)
        await snapshot(page, testInfo, 'mobile-statistics-' + theme, ['.stat-header__summary', '.stat-chart'])
        await overrideRoute(token, 'POST', '/bookkeeping/statistics/getLineChart',
            { data: [{ date: '11-07', inflowMoney: 0, flowOutMoney: 0 }] })
        await page.locator('.stat-header__arrow').first().click()
        await assertAmount(summary.first(), baseline ? '0.00' : '¥0.00', baseline ? 'rgb(255, 255, 255)' : neutral)
    })
}
