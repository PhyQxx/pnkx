/**
 * AC-01 ~ AC-05 确定性 Playwright 自动化验收脚本
 * 覆盖：
 * - AC-01 同屏与不滚动（390x844 / 768x900 force=mobile / 390x667 + 安全区，亮暗，支出/收入/转账）
 * - AC-02 字段可达（>3 一级分类替换第 3 格与前两格稳定、分页与返回保留页、取消恢复、备注/AI 键盘互斥与焦点恢复、转账校验、多附件固定行高与预览切换）
 * - AC-03 状态与提交（加载/空态/失败重试/403 无权限、新建/编辑右侧删除二次确认/保存失败留草稿重试、类型快速切换竞态保护）
 * - AC-04 分类图标（本地资源键/PC sprite/Vant/URL/空/#/未知名/失效 URL、二级继承一级、最近使用 clock-o + 子项、RecordCard 转账默认与兼容、换值重置失败态）
 * - AC-05 应用图标（/m/function 普通组 + 情侣空间、有效数据库图标优先于 emoji、空/无效/失效回退 apps-o、换图刷新即变、缓存与原路由跳转、亮暗辨识）
 */
import { createRequire } from 'node:module'
import { spawn } from 'node:child_process'
import { mkdir } from 'node:fs/promises'
import path from 'node:path'

const PROJECT_DIR = path.resolve(process.cwd())
const require = createRequire(new URL('../package.json', import.meta.url))
const { chromium } = require('@playwright/test')

const PORT = Number(process.env.VERIFY_PORT || 14174)
const BASE_URL = `http://127.0.0.1:${PORT}`
const EVIDENCE_DIR = process.env.QUICK_ENTRY_EVIDENCE_DIR

const MOCK_SVG_ICON = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" width="24" height="24"><circle cx="12" cy="12" r="10" fill="#2563eb"/><path d="M8 12l3 3 5-6" stroke="#fff" stroke-width="2" fill="none"/></svg>`

const EXPENSE_CATS = [
    {
        id: null,
        typeName: '最近使用',
        typeLevel: '0',
        typeIcon: '最近',
        children: [
            { id: 12, typeParentId: 10, typeName: '午餐', typeIcon: 'c-zaowuwancan', typeDifference: '1' },
            { id: 42, typeParentId: 40, typeName: '箱包配饰', typeIcon: '', typeDifference: '1' }
        ]
    },
    {
        id: 10,
        typeName: '餐饮美食',
        typeIcon: 'c-zaowuwancan',
        typeDifference: '1',
        children: [
            { id: 12, typeParentId: 10, typeName: '午餐', typeIcon: 'c-zaowuwancan', typeDifference: '1' },
            { id: 13, typeParentId: 10, typeName: '晚餐继承', typeIcon: '', typeDifference: '1' },
            { id: 14, typeParentId: 10, typeName: '早餐Vant', typeIcon: 'gift-o', typeDifference: '1' },
            { id: 15, typeParentId: 10, typeName: '咖啡URL', typeIcon: '/profile/upload/coffee.svg?v=2', typeDifference: '1' },
            { id: 16, typeParentId: 10, typeName: '坏图继承', typeIcon: 'https://invalid.example.test/broken-cat.png', typeDifference: '1' },
            { id: 17, typeParentId: 10, typeName: '夜宵', typeIcon: 'c-shipinjiushui', typeDifference: '1' },
            { id: 18, typeParentId: 10, typeName: '零食', typeIcon: 'c-shuiguolingshi', typeDifference: '1' },
            { id: 19, typeParentId: 10, typeName: '买菜', typeIcon: 'c-huacai', typeDifference: '1' },
            { id: 110, typeParentId: 10, typeName: '聚餐', typeIcon: 'c-juhui', typeDifference: '1' }
        ]
    },
    {
        id: 20,
        typeName: '交通出行',
        typeIcon: 'c-交通',
        typeDifference: '1',
        children: [
            { id: 21, typeParentId: 20, typeName: '地铁', typeIcon: 'c-jiaotong', typeDifference: '1' },
            { id: 22, typeParentId: 20, typeName: '打车', typeIcon: 'c-chuzuche', typeDifference: '1' }
        ]
    },
    {
        id: 30,
        typeName: '居家物业',
        typeIcon: 'c-jijiawuye',
        typeDifference: '1',
        children: [
            { id: 31, typeParentId: 30, typeName: '水电', typeIcon: 'c-shuidian', typeDifference: '1' }
        ]
    },
    {
        id: 40,
        typeName: '服饰购物',
        typeIcon: 'c-yifushipin',
        typeDifference: '1',
        children: [
            { id: 41, typeParentId: 40, typeName: '衣服', typeIcon: 'c-yifushipin', typeDifference: '1' },
            { id: 42, typeParentId: 40, typeName: '箱包配饰', typeIcon: '', typeDifference: '1' }
        ]
    },
    {
        id: 45,
        typeName: '休闲娱乐',
        typeIcon: 'c-yule',
        typeDifference: '1',
        children: [
            { id: 46, typeParentId: 45, typeName: '电影', typeIcon: 'c-yule', typeDifference: '1' }
        ]
    },
    {
        id: 50,
        typeName: '无图分类',
        typeIcon: '#',
        typeDifference: '1',
        children: [
            { id: 51, typeParentId: 50, typeName: '未知子项', typeIcon: 'not-a-valid-icon', typeDifference: '1' }
        ]
    },
    {
        id: 55,
        typeName: '医疗健康',
        typeIcon: 'c-yiliao',
        typeDifference: '1',
        children: []
    },
    {
        id: 56,
        typeName: '教育学习',
        typeIcon: 'c-xuexi',
        typeDifference: '1',
        children: []
    }
]

const INCOME_CATS = [
    {
        id: 60,
        typeName: '工资收入',
        typeIcon: 'c-gongzi',
        typeDifference: '0',
        children: [
            { id: 61, typeParentId: 60, typeName: '月薪', typeIcon: 'c-gongzishouru', typeDifference: '0' },
            { id: 62, typeParentId: 60, typeName: '奖金', typeIcon: 'c-jiangjin', typeDifference: '0' }
        ]
    },
    {
        id: 70,
        typeName: '理财收益',
        typeIcon: 'c-touzi',
        typeDifference: '0',
        children: []
    },
    {
        id: 80,
        typeName: '人情红包',
        typeIcon: 'c-hongbao',
        typeDifference: '0',
        children: []
    },
    {
        id: 90,
        typeName: '其他收入',
        typeIcon: 'gold-coin-o',
        typeDifference: '0',
        children: []
    }
]

const ACCOUNTS = [
    {
        accountName: '银行卡',
        children: [
            { id: 71, accountName: '中国工商银行工资储蓄超级长名称账户尾号8866', balance: '12500.50' },
            { id: 72, accountName: '招商银行信用卡', balance: '3200.00' },
            { id: 73, accountName: '建设银行储蓄卡', balance: '8800.00' },
            { id: 74, accountName: '农业银行卡', balance: '2400.00' },
            { id: 75, accountName: '中国银行卡', balance: '1500.00' },
            { id: 77, accountName: '交通银行卡', balance: '1100.00' },
            { id: 76, accountName: '邮政储蓄卡', balance: '900.00' }
        ]
    }
]

const results = []
function check(ac, name, pass, detail) {
    results.push({ ac, name, pass: Boolean(pass), detail })
    console.log(`[${pass ? 'PASS' : 'FAIL'}] ${ac} | ${name} — ${detail}`)
}

async function waitForServer(url, timeoutMs = 45000) {
    const start = Date.now()
    while (Date.now() - start < timeoutMs) {
        try {
            const res = await fetch(url)
            if (res.ok) return
        } catch { /* retry */ }
        await new Promise(r => setTimeout(r, 400))
    }
    throw new Error('Vite server start timeout')
}

async function createCtx(browser, {
    width = 390,
    height = 844,
    dark = false,
    forceMode = null,
    safeTop = 0,
    safeBottom = 0,
    handlers = {}
} = {}) {
    const context = await browser.newContext({
        viewport: { width, height },
        deviceScaleFactor: 2,
        hasTouch: true,
        isMobile: width < 768,
        serviceWorkers: 'block'
    })
    await context.addInitScript(({ dark, forceMode, safeTop, safeBottom }) => {
        localStorage.setItem('Admin-Token', 'verify-token')
        localStorage.setItem('App-Theme', dark ? 'dark' : 'light')
        localStorage.removeItem('bolgMenu')
        if (forceMode) localStorage.setItem('pnkx-force-mode', forceMode)
        else localStorage.removeItem('pnkx-force-mode')
        if (safeTop) document.documentElement.style.setProperty('--pnkx-safe-top', safeTop + 'px')
        if (safeBottom) document.documentElement.style.setProperty('--pnkx-safe-bottom', safeBottom + 'px')
    }, { dark, forceMode, safeTop, safeBottom })

    await context.routeWebSocket(/.*/, ws => ws.close())
    await context.route('**/*', async route => {
        const req = route.request()
        const url = new URL(req.url())
        if (url.hostname === 'invalid.example.test') {
            return route.fulfill({ status: 404, body: 'not found' })
        }
        if (url.origin !== BASE_URL) return route.abort()

        if (url.pathname.startsWith('/dev-api/profile/upload/') || url.pathname.startsWith('/profile/upload/')) {
            return route.fulfill({ status: 200, contentType: 'image/svg+xml', body: MOCK_SVG_ICON })
        }

        let ep = null
        if (url.pathname.startsWith('/dev-api/')) ep = url.pathname.slice('/dev-api'.length)
        else if (url.pathname.startsWith('/prod-api/')) ep = url.pathname.slice('/prod-api'.length)
        if (!ep) return route.continue()

        const key = `${req.method()} ${ep}`
        if (handlers[key]) {
            return handlers[key](route, req, url)
        }
        if (handlers[ep]) {
            return handlers[ep](route, req, url)
        }

        const respond = body => route.fulfill({ status: 200, json: { code: 200, msg: 'ok', ...body } })
        if (ep === '/getInfo') return respond({ roles: ['admin'], permissions: ['*:*:*'], user: { userId: 1, userName: 'admin', nickName: '测试用户', avatar: '' } })
        if (ep === '/getRouters') return respond({ data: [] })
        if (ep === '/life/features') return respond({ data: {} })
        if (ep === '/bookkeeping/classification/getClassificationList') {
            const diff = url.searchParams.get('typeDifference')
            return respond({ data: diff === '0' ? INCOME_CATS : EXPENSE_CATS })
        }
        if (ep === '/bookkeeping/account/getAccountList') return respond({ data: ACCOUNTS })
        if (ep === '/commemorationDay/list') return respond({ rows: [{ id: 1, name: '恋爱纪念日' }, { id: 2, name: '结婚周年' }], total: 2 })
        if (ep === '/common/upload') return respond({ url: `/dev-api/profile/upload/att-${Date.now()}.svg` })
        if (ep === '/bookkeeping/record' && (req.method() === 'POST' || req.method() === 'PUT')) return respond({ msg: '保存成功' })
        return respond({ data: [], rows: [], total: 0 })
    })

    const page = await context.newPage()
    return { context, page }
}

const vite = spawn('npx', ['vite', '--port', String(PORT), '--strictPort', '--host', '127.0.0.1'], {
    cwd: PROJECT_DIR,
    stdio: 'ignore'
})

let browser
try {
    await waitForServer(BASE_URL)
    browser = await chromium.launch()
    if (EVIDENCE_DIR) await mkdir(EVIDENCE_DIR, { recursive: true })

    // ==================== AC-01: 同屏与不滚动 ====================
    const ac01Matrix = [
        { label: '390x844-light', width: 390, height: 844, dark: false, forceMode: null, safeTop: 0, safeBottom: 0 },
        { label: '390x844-dark', width: 390, height: 844, dark: true, forceMode: null, safeTop: 0, safeBottom: 0 },
        { label: '768x900-light', width: 768, height: 900, dark: false, forceMode: 'mobile', safeTop: 0, safeBottom: 0 },
        { label: '768x900-dark', width: 768, height: 900, dark: true, forceMode: 'mobile', safeTop: 0, safeBottom: 0 },
        { label: '390x667-safe-light', width: 390, height: 667, dark: false, forceMode: null, safeTop: 20, safeBottom: 34 },
        { label: '390x667-safe-dark', width: 390, height: 667, dark: true, forceMode: null, safeTop: 20, safeBottom: 34 }
    ]

    for (const cfg of ac01Matrix) {
        const { context, page } = await createCtx(browser, cfg)
        await page.goto(`${BASE_URL}/m/bookkeeping/record/add`, { waitUntil: 'networkidle' })
        await page.waitForTimeout(300)

        const scrollers = ['html', 'body', '.m-app', '.m-app__body', '.m-app__main',
            '[data-test="quick-entry-page"]', '[data-test="quick-entry-form"]', '[data-test="quick-entry-keypad"]']
        const readScrollOffsets = () => page.evaluate(selectors => [window.scrollY, ...selectors.map(selector =>
            document.querySelector(selector)?.scrollTop)], scrollers)
        const touchSession = cfg.forceMode ? await context.newCDPSession(page) : null
        for (const tabLabel of ['支出', '收入', '转账']) {
            await page.locator('.add-record__tab-item', { hasText: tabLabel }).click()
            await page.waitForTimeout(250)

            const formBox = await page.locator('[data-test="quick-entry-form"]').boundingBox()
            await page.mouse.move(formBox.x + formBox.width / 2, formBox.y + formBox.height / 2)
            const scrollBefore = await readScrollOffsets()
            await page.mouse.wheel(0, 400)
            await page.waitForTimeout(100)
            const scrollAfterWheel = await readScrollOffsets()
            if (touchSession) {
                const x = cfg.width / 2
                await touchSession.send('Input.dispatchTouchEvent', { type: 'touchStart', touchPoints: [{ x, y: 560 }] })
                await touchSession.send('Input.dispatchTouchEvent', { type: 'touchMove', touchPoints: [{ x, y: 420 }] })
                await touchSession.send('Input.dispatchTouchEvent', { type: 'touchMove', touchPoints: [{ x, y: 260 }] })
                await touchSession.send('Input.dispatchTouchEvent', { type: 'touchEnd', touchPoints: [] })
                await page.waitForTimeout(100)
            }
            const scrollAfterTouch = await readScrollOffsets()

            const metrics = await page.evaluate(() => {
                const doc = document.documentElement
                const form = document.querySelector('[data-test="quick-entry-form"]')
                const root = document.querySelector('[data-test="quick-entry-page"]')
                const remark = document.querySelector('[data-test="remark-trigger"]')
                const keypad = document.querySelector('[data-test="quick-entry-keypad"]')
                const frame = document.querySelector('.add-record__frame')
                const shell = document.querySelector('.m-app__main')
                const horizontalBounds = el => {
                    const { left, right, width } = el.getBoundingClientRect()
                    return { left, right, width }
                }
                const controls = Array.from(document.querySelectorAll('.add-record button:not([disabled])'))
                const outOfView = controls.filter(el => {
                    const r = el.getBoundingClientRect()
                    return r.width > 0 && (r.top < 0 || r.bottom > window.innerHeight + 1
                        || r.left < 0 || r.right > window.innerWidth + 1)
                }).length
                const smallTouch = controls.filter(el => {
                    const r = el.getBoundingClientRect()
                    return r.width > 0 && r.height < 43.5
                }).map(el => ({ text: el.textContent.trim(), h: Math.round(el.getBoundingClientRect().height) }))

                const remarkRect = remark ? remark.getBoundingClientRect() : null
                const keypadRect = keypad ? keypad.getBoundingClientRect() : null
                const keypadPos = keypad ? getComputedStyle(keypad).position : ''

                return {
                    docDiff: doc.scrollHeight - doc.clientHeight,
                    rootDiff: root ? root.scrollHeight - root.clientHeight : 999,
                    formDiff: form ? form.scrollHeight - form.clientHeight : 999,
                    keypadDiff: keypad.scrollHeight - keypad.clientHeight,
                    outOfView,
                    smallTouch,
                    remarkAboveKeypad: Boolean(remarkRect && keypadRect && remarkRect.bottom <= keypadRect.top),
                    remarkBottom: remarkRect ? Math.round(remarkRect.bottom) : -1,
                    keypadTop: keypadRect ? Math.round(keypadRect.top) : -1,
                    keypadPos,
                    viewport: [window.innerWidth, window.innerHeight],
                    forcedMode: localStorage.getItem('pnkx-force-mode'),
                    shell: horizontalBounds(shell),
                    frame: horizontalBounds(frame),
                    frameContentWidth: frame.clientWidth,
                    form: horizontalBounds(form),
                    keypad: horizontalBounds(keypad)
                }
            })

            const near = (actual, expected) => Math.abs(actual - expected) <= 1
            const centered = (bounds, container) => near(bounds.left + bounds.right, container.left + container.right)
            const viewport = { left: 0, right: cfg.width }
            const forcedWidthOk = !cfg.forceMode || (
                metrics.forcedMode === 'mobile' && metrics.viewport[0] === 768 && metrics.viewport[1] === 900
                && near(metrics.shell.width, 680) && centered(metrics.shell, viewport)
                && near(metrics.frame.width, 560) && centered(metrics.frame, metrics.shell)
                && [metrics.form, metrics.keypad].every(bounds => near(bounds.width, metrics.frameContentWidth) && centered(bounds, metrics.frame))
            )
            const pass = metrics.docDiff <= 1
                && metrics.rootDiff <= 1
                && metrics.formDiff <= 1
                && metrics.keypadDiff <= 1
                && [scrollBefore, scrollAfterWheel, scrollAfterTouch].every(offsets => offsets.every(offset => offset === 0))
                && metrics.outOfView === 0
                && metrics.smallTouch.length === 0
                && metrics.remarkAboveKeypad
                && metrics.keypadPos !== 'fixed'
                && forcedWidthOk

            check('AC-01', `${cfg.label} / ${tabLabel}`, pass,
                JSON.stringify({ ...metrics, scrollBefore, scrollAfterWheel, ...(touchSession && { scrollAfterTouch }) }))

            if (cfg.forceMode) {
                const trigger = page.locator('[data-test="remark-trigger"]')
                const textarea = page.locator('[data-test="remark-textarea"]')
                const confirm = page.locator('[data-test="remark-confirm"]')
                await trigger.click()
                await textarea.fill(`${tabLabel}备注验证\n第二行`)
                const disabled = await page.locator('.calc').getAttribute('aria-disabled')
                await confirm.click()
                await textarea.waitFor({ state: 'hidden' })
                await page.waitForFunction(() => document.activeElement?.dataset.test === 'remark-trigger')
                const summary = await trigger.locator('.add-record__chip-text').textContent()
                const restored = await page.locator('.calc').getAttribute('aria-disabled')
                check('AC-02', `${cfg.label} / ${tabLabel}备注可达`,
                    disabled === 'true' && summary.trim() === `${tabLabel}备注验证` && restored === null,
                    `摘要=${summary.trim()}，数字键盘已恢复，焦点回到备注入口`)
                if (EVIDENCE_DIR) {
                    await page.screenshot({ path: path.join(EVIDENCE_DIR, `add-${cfg.label}-${tabLabel}.png`), animations: 'disabled', scale: 'css' })
                }
            }
        }
        await context.close()
    }

    // ==================== AC-02: 字段可达 ====================
    {
        const submitted = []
        const { context, page } = await createCtx(browser, {
            width: 390,
            height: 844,
            dark: false,
            handlers: {
                'POST /bookkeeping/record': async (route, req) => {
                    submitted.push(req.postDataJSON())
                    await route.fulfill({ status: 200, json: { code: 200, msg: '新增成功' } })
                }
            }
        })
        await page.goto(`${BASE_URL}/m/bookkeeping/record/add`, { waitUntil: 'networkidle' })
        await page.waitForTimeout(300)

        // 1. 初始前两格：餐饮美食、交通出行，第三格居家物业，第四格全部分类
        const initialGrid = await page.locator('.add-record__category-item .add-record__category-label').allTextContents()
        check('AC-02', '初始一级分类四列布局',
            initialGrid.length === 4 && initialGrid[0] === '餐饮美食' && initialGrid[1] === '交通出行' && initialGrid[3] === '全部分类',
            `grid=${JSON.stringify(initialGrid)}`)

        // 2. 全部分类 -> 翻页到第 2 页 -> 点二级分类 -> 返回一级保留第 2 页 -> 选最后一项叶子「教育学习」
        await page.locator('.add-record__category-item--all').click()
        await page.waitForTimeout(200)
        const pageInfo1 = await page.locator('[data-test="category-page-info"]').textContent()
        await page.locator('[data-test="category-pager"] button', { hasText: '下一页' }).click()
        await page.waitForTimeout(150)
        const pageInfo2 = await page.locator('[data-test="category-page-info"]').textContent()
        // 点「无图分类」(有子项)进入二级，再返回一级，页码应仍为第 2 页
        await page.locator('[data-test="category-sheet"] .add-record__picker-item', { hasText: '无图分类' }).click()
        await page.waitForTimeout(150)
        await page.locator('[data-test="back-to-primary-btn"]').click()
        await page.waitForTimeout(150)
        const pageInfoBack = await page.locator('[data-test="category-page-info"]').textContent()
        // 选最后一项叶子「教育学习」
        await page.locator('[data-test="category-sheet"] .add-record__picker-item', { hasText: '教育学习' }).click()
        await page.waitForTimeout(200)
        const afterSwapGrid = await page.locator('.add-record__category-item .add-record__category-label').allTextContents()
        check('AC-02', '全部分类分页、返回一级保留页码、选后方分类替换第3格且前两格稳定',
            pageInfo1.includes('1 /') && pageInfo2.includes('2 /') && pageInfoBack.includes('2 /')
            && afterSwapGrid[0] === '餐饮美食' && afterSwapGrid[1] === '交通出行' && afterSwapGrid[2] === '教育学习' && afterSwapGrid[3] === '全部分类',
            `pages=${pageInfo1.trim()}->${pageInfo2.trim()}->${pageInfoBack.trim()}, grid=${JSON.stringify(afterSwapGrid)}`)

        // 3. 点击有子项的一级分类「餐饮美食」-> 分页选第2页子项前先点「取消」，验证恢复原选择「教育学习」
        await page.locator('.add-record__category-item', { hasText: '餐饮美食' }).click()
        await page.waitForTimeout(200)
        await page.locator('[data-test="category-sheet"] .add-record__picker-cancel').click()
        await page.waitForTimeout(150)
        const restoredChip = await page.locator('[data-test="current-category-trigger"] .add-record__chip-text').textContent()
        check('AC-02', '二级分类选择取消恢复原选择', restoredChip.trim() === '教育学习', `chip=${restoredChip.trim()}`)

        // 4. 长二级列表分页选到最后一项「聚餐」
        await page.locator('.add-record__category-item', { hasText: '餐饮美食' }).click()
        await page.waitForTimeout(150)
        await page.locator('[data-test="category-pager"] button', { hasText: '下一页' }).click()
        await page.waitForTimeout(150)
        await page.locator('[data-test="category-sheet"] .add-record__picker-item', { hasText: '聚餐' }).click()
        await page.waitForTimeout(150)
        const pickedLastSub = await page.locator('[data-test="current-category-trigger"] .add-record__chip-text').textContent()
        check('AC-02', '长二级列表分页选到最后一项', pickedLastSub.trim() === '聚餐', `selected=${pickedLastSub.trim()}`)

        // 5. 长账户名与分页选择
        const accTitle = await page.locator('[data-test="account-trigger"]').getAttribute('title')
        await page.locator('[data-test="account-trigger"]').click()
        await page.waitForTimeout(150)
        await page.locator('[data-test="account-pager"] button', { hasText: '下一页' }).click()
        await page.waitForTimeout(150)
        await page.locator('[data-test="account-sheet"] .add-record__account-item', { hasText: '邮政储蓄卡' }).click()
        await page.waitForTimeout(150)
        const pickedAcc = await page.locator('[data-test="account-trigger"] .add-record__chip-text').textContent()
        check('AC-02', '长账户名完整无障碍名称与分页选末项',
            accTitle.includes('中国工商银行工资储蓄超级长名称账户尾号8866') && pickedAcc.trim() === '邮政储蓄卡',
            `title=${accTitle}, picked=${pickedAcc.trim()}`)

        // 6. 备注编辑层与键盘互斥、取消保原值、完成保留算式与焦点回归
        for (const k of ['1', '2', '+', '3']) {
            await page.locator('.calc__key', { hasText: new RegExp('^' + k.replace('+', '\\+') + '$') }).click()
        }
        const exprBefore = await page.locator('.add-record__amount-process').textContent()
        await page.locator('[data-test="remark-trigger"]').click()
        await page.waitForTimeout(200)
        const keypadDisabledDuringRemark = await page.locator('.calc').getAttribute('aria-disabled')
        await page.locator('[data-test="remark-textarea"]').fill('临时草稿取消不保存')
        await page.locator('[data-test="remark-sheet"] .add-record__picker-cancel').click()
        await page.waitForTimeout(200)
        const remarkAfterCancel = await page.locator('[data-test="remark-trigger"] .add-record__chip-text').textContent()
        const focusRestoredAfterCancel = await page.evaluate(() => document.activeElement?.getAttribute('data-test'))
        await page.locator('[data-test="remark-trigger"]').click()
        await page.waitForTimeout(150)
        await page.locator('[data-test="remark-textarea"]').fill('第一行摘要备注\n第二行详情')
        await page.locator('[data-test="remark-confirm"]').click()
        await page.waitForTimeout(200)
        const remarkAfterConfirm = await page.locator('[data-test="remark-trigger"] .add-record__chip-text').textContent()
        const exprAfter = await page.locator('.add-record__amount-process').textContent()
        const keypadEnabledAfter = await page.locator('.calc').getAttribute('aria-disabled')
        check('AC-02', '备注键盘互斥、取消保原值、完成恢复算式与焦点',
            keypadDisabledDuringRemark === 'true' && remarkAfterCancel.trim() === '填备注'
            && focusRestoredAfterCancel === 'remark-trigger' && remarkAfterConfirm.trim() === '第一行摘要备注'
            && exprBefore === exprAfter && !keypadEnabledAfter,
            `disabled=${keypadDisabledDuringRemark}->${keypadEnabledAfter}, focus=${focusRestoredAfterCancel}, expr=${exprBefore}/${exprAfter}`)

        // 7. 多附件上传：入口行高固定 44px、显示数量、预览逐张切换
        const rowHBefore = Math.round((await page.locator('[data-test="attachment-trigger"]').boundingBox()).height)
        await page.locator('input[type="file"]').setInputFiles([
            { name: 'a.svg', mimeType: 'image/svg+xml', buffer: Buffer.from(MOCK_SVG_ICON) },
            { name: 'b.svg', mimeType: 'image/svg+xml', buffer: Buffer.from(MOCK_SVG_ICON) }
        ])
        await page.waitForTimeout(400)
        const attachText = await page.locator('[data-test="attachment-trigger"]').textContent()
        const rowHAfter = Math.round((await page.locator('[data-test="attachment-trigger"]').boundingBox()).height)
        await page.locator('[data-test="attachment-trigger"]').click()
        await page.waitForTimeout(200)
        const idx1 = await page.locator('[data-test="attachment-index"]').textContent()
        await page.locator('[data-test="attachment-sheet"] button', { hasText: '上一张' }).click()
        await page.waitForTimeout(100)
        const idx0 = await page.locator('[data-test="attachment-index"]').textContent()
        await page.locator('[data-test="attachment-sheet"] .add-record__picker-cancel').click()
        check('AC-02', '多附件固定入口高度与预览逐张切换',
            attachText.includes('附件 2') && rowHBefore === 44 && rowHAfter === 44 && idx1.includes('2 / 2') && idx0.includes('1 / 2'),
            `text=${attachText.trim()}, h=${rowHBefore}->${rowHAfter}, idx=${idx1.trim()}->${idx0.trim()}`)

        // 8. 转账双账户不能相同校验 + 填备注提交
        await page.locator('.add-record__tab-item', { hasText: '转账' }).click()
        await page.waitForTimeout(250)
        // 把转入账户改成与转出相同的 71
        await page.locator('[data-test="transfer-in-trigger"]').click()
        await page.waitForTimeout(150)
        await page.locator('[data-test="account-sheet"] .add-record__account-item').first().click()
        await page.waitForTimeout(150)
        await page.locator('.calc__key--confirm').click()
        await page.waitForTimeout(200)
        const sameAccToast = await page.locator('.van-toast', { hasText: '不能相同' }).isVisible()
        // 改回招商银行信用卡并提交
        await page.locator('[data-test="transfer-in-trigger"]').click()
        await page.waitForTimeout(150)
        await page.locator('[data-test="account-sheet"] .add-record__account-item', { hasText: '招商银行信用卡' }).click()
        await page.waitForTimeout(150)
        await page.locator('.calc__key--confirm').click()
        await page.waitForTimeout(300)
        check('AC-02', '转账同账户拦截与合法转账提交(type=0)',
            sameAccToast && submitted.length === 1 && submitted[0].type === 0 && submitted[0].typeDifference === '2',
            `sameAccToast=${sameAccToast}, payload=${JSON.stringify(submitted[0])}`)
        await context.close()
    }

    // ==================== AC-03: 状态与提交 ====================
    {
        // 3.1 加载态与暂停提交 + 失败原地重试
        let catAttempt = 0
        const { context, page } = await createCtx(browser, {
            handlers: {
                '/bookkeeping/classification/getClassificationList': async route => {
                    catAttempt += 1
                    if (catAttempt === 1) {
                        await new Promise(r => setTimeout(r, 450))
                        return route.fulfill({ status: 500, json: { code: 500, msg: '分类服务异常' } })
                    }
                    return route.fulfill({ status: 200, json: { code: 200, data: EXPENSE_CATS } })
                }
            }
        })
        await page.goto(`${BASE_URL}/m/bookkeeping/record/add`, { waitUntil: 'domcontentloaded' })
        await page.locator('.add-record__category-skeleton').waitFor({ state: 'visible', timeout: 5000 })
        const loadingSkeleton = await page.locator('.add-record__category-skeleton').isVisible()
        const confirmDisabledDuringLoad = await page.locator('.calc__key--confirm').isDisabled()
        await page.locator('.add-record__inline-status--error').waitFor({ state: 'visible', timeout: 5000 })
        const errorVisible = await page.locator('.add-record__inline-status--error').isVisible()
        await page.locator('.add-record__retry-btn').click()
        await page.waitForTimeout(300)
        const recovered = (await page.locator('.add-record__category-item').count()) === 4
        check('AC-03', '加载骨架暂停提交与失败原地重试恢复',
            loadingSkeleton && confirmDisabledDuringLoad && errorVisible && recovered,
            `skeleton=${loadingSkeleton}, blocked=${confirmDisabledDuringLoad}, err=${errorVisible}, recovered=${recovered}`)
        await context.close()
    }

    {
        // 3.2 空态（空分类/空账户/空纪念日仍可选不关联 + 备注数字可用）
        const { context, page } = await createCtx(browser, {
            handlers: {
                '/bookkeeping/classification/getClassificationList': route => route.fulfill({ status: 200, json: { code: 200, data: [] } }),
                '/bookkeeping/account/getAccountList': route => route.fulfill({ status: 200, json: { code: 200, data: [] } }),
                '/commemorationDay/list': route => route.fulfill({ status: 200, json: { code: 200, rows: [], total: 0 } })
            }
        })
        await page.goto(`${BASE_URL}/m/bookkeeping/record/add`, { waitUntil: 'networkidle' })
        await page.waitForTimeout(250)
        const emptyCat = await page.locator('.add-record__inline-status', { hasText: '暂无可用分类' }).isVisible()
        const emptyAcc = await page.locator('[data-test="account-trigger"]', { hasText: '暂无可用账户' }).isVisible()
        await page.locator('[data-test="commemoration-trigger"]').click()
        await page.waitForTimeout(150)
        const hasNoneOption = await page.locator('[data-test="commemoration-sheet"] .add-record__picker-item', { hasText: '不关联纪念日' }).isVisible()
        await page.locator('[data-test="commemoration-sheet"] .add-record__picker-item', { hasText: '不关联纪念日' }).click()
        await page.locator('.calc__key', { hasText: /^5$/ }).click()
        const amountTyped = await page.locator('.add-record__amount-process').textContent()
        check('AC-03', '空数据清晰提示、纪念日空态可选不关联且键盘可用',
            emptyCat && emptyAcc && hasNoneOption && amountTyped.trim() === '5',
            `emptyCat=${emptyCat}, emptyAcc=${emptyAcc}, noneOpt=${hasNoneOption}, typed=${amountTyped}`)
        await context.close()
    }

    {
        // 3.3 403 无权限态停用提交
        const { context, page } = await createCtx(browser, {
            handlers: {
                '/bookkeeping/classification/getClassificationList': route => route.fulfill({ status: 403, json: { code: 403, msg: '无权限' } })
            }
        })
        await page.goto(`${BASE_URL}/m/bookkeeping/record/add`, { waitUntil: 'networkidle' })
        await page.waitForTimeout(250)
        const forbiddenBanner = await page.locator('.add-record__inline-status--forbidden').isVisible()
        const confirmDisabled = await page.locator('.calc__key--confirm').isDisabled()
        check('AC-03', '403 无权限区域提示并停用受限提交',
            forbiddenBanner && confirmDisabled,
            `banner=${forbiddenBanner}, disabled=${confirmDisabled}`)
        await context.close()
    }

    {
        // 3.4 编辑删除二次确认 + 保存失败留草稿重试 + AI 失败保留原文
        let saveCalls = 0
        let deleted = false
        const { context, page } = await createCtx(browser, {
            handlers: {
                'GET /bookkeeping/record/701': route => route.fulfill({
                    status: 200,
                    json: {
                        code: 200,
                        data: {
                            id: 701, money: 88, payTime: '2026-12-08 12:00:00', remark: '原始备注',
                            type: 12, typeDifference: '1', account: 71, images: '/dev-api/profile/upload/old.svg',
                            typeObject: { id: 12, typeParentId: 10, typeName: '午餐', typeIcon: 'c-zaowuwancan', typeDifference: '1' }
                        }
                    }
                }),
                'PUT /bookkeeping/record': route => {
                    saveCalls += 1
                    if (saveCalls === 1) return route.fulfill({ status: 500, json: { code: 500, msg: '模拟保存失败' } })
                    return route.fulfill({ status: 200, json: { code: 200, msg: '修改成功' } })
                },
                'DELETE /bookkeeping/record/701': route => {
                    deleted = true
                    return route.fulfill({ status: 200, json: { code: 200, msg: '删除成功' } })
                },
                'POST /bookkeeping/record/aiParse': route => route.fulfill({ status: 500, json: { code: 500, msg: 'AI 失败' } })
            }
        })
        await page.goto(`${BASE_URL}/m/bookkeeping/record/add?recordId=701`, { waitUntil: 'networkidle' })
        await page.waitForTimeout(350)

        // AI 失败保留原文本
        await page.locator('.add-record__ai-toggle').click()
        await page.waitForTimeout(150)
        await page.locator('input.add-record__ai-input').fill('咖啡35元保留原文')
        await page.locator('.add-record__ai-parse-btn').click()
        await page.waitForTimeout(300)
        const aiTextKept = await page.locator('input.add-record__ai-input').inputValue()
        await page.locator('[data-test="ai-sheet"] .add-record__picker-cancel').click()
        await page.waitForTimeout(150)

        // 编辑模式删除按钮二次确认（点取消不删）
        await page.locator('.add-record__delete-btn').click()
        await page.waitForTimeout(200)
        const confirmDialogVisible = await page.locator('.van-dialog').isVisible()
        await page.locator('.van-dialog__cancel').click()
        await page.waitForTimeout(150)

        // 保存失败保留草稿并可重试成功
        await page.locator('.calc__key--confirm').click()
        await page.waitForTimeout(350)
        const remarkKept = await page.locator('[data-test="remark-trigger"] .add-record__chip-text').textContent()
        const attachKept = await page.locator('[data-test="attachment-trigger"]').textContent()
        await page.locator('.calc__key--confirm').click()
        await page.waitForTimeout(350)
        check('AC-03', '编辑删除二次确认、AI 失败留原文、保存失败留草稿重试',
            aiTextKept === '咖啡35元保留原文' && confirmDialogVisible && !deleted
            && remarkKept.trim() === '原始备注' && attachKept.includes('附件 1') && saveCalls === 2,
            `aiKept=${aiTextKept}, delDialog=${confirmDialogVisible}, deleted=${deleted}, remark=${remarkKept.trim()}, saveCalls=${saveCalls}`)
        await context.close()
    }

    {
        // 3.5 类型快速切换竞态保护（旧支出慢响应不得覆盖新收入）
        const { context, page } = await createCtx(browser, {
            handlers: {
                '/bookkeeping/classification/getClassificationList': async (route, req, url) => {
                    const diff = url.searchParams.get('typeDifference')
                    if (diff === '1') {
                        await new Promise(r => setTimeout(r, 600))
                        return route.fulfill({ status: 200, json: { code: 200, data: EXPENSE_CATS } })
                    }
                    await new Promise(r => setTimeout(r, 40))
                    return route.fulfill({ status: 200, json: { code: 200, data: INCOME_CATS } })
                }
            }
        })
        await page.goto(`${BASE_URL}/m/bookkeeping/record/add`, { waitUntil: 'domcontentloaded' })
        await page.waitForTimeout(100)
        await page.locator('.add-record__tab-item', { hasText: '收入' }).click()
        await page.waitForTimeout(800)
        const labels = await page.locator('.add-record__category-item .add-record__category-label').allTextContents()
        check('AC-03', '类型快速切换竞态保护（慢旧响应不覆盖当前类型）',
            labels.includes('工资收入') && !labels.includes('餐饮美食'),
            `labels=${JSON.stringify(labels)}`)
        await context.close()
    }

    // ==================== AC-04: 分类与 RecordCard 图标 ====================
    {
        const { context, page } = await createCtx(browser, {
            handlers: {
                '/bookkeeping/classification/getClassificationList': (route, req, url) => route.fulfill({
                    json: { code: 200, data: url.searchParams.get('typeDifference') === '1' ? [EXPENSE_CATS[0]] : [INCOME_CATS[0]] }
                })
            }
        })
        await page.goto(`${BASE_URL}/m/bookkeeping/record/add`, { waitUntil: 'networkidle' })
        const all = page.getByRole('button', { name: '全部分类', exact: true })
        const pickerItems = page.locator('[data-test="category-sheet"] .add-record__picker-item')
        const isInFourthColumn = () => all.evaluate(el => {
            const grid = el.parentElement.getBoundingClientRect()
            const button = el.getBoundingClientRect()
            return Math.abs(button.right - grid.right) <= 1 && button.left >= grid.left + grid.width * 0.75
        })
        const hasRecentEntry = await all.isVisible()
        let selectedRecent = ''
        let recentGroupIcon = ''
        let recentEntryInFourthColumn = false
        if (hasRecentEntry) {
            recentEntryInFourthColumn = await isInFourthColumn()
            await all.click()
            const recentGroup = pickerItems.filter({ hasText: '最近使用' })
            recentGroupIcon = await recentGroup.locator('.m-data-icon').getAttribute('data-icon-value')
            await recentGroup.click()
            await pickerItems.filter({ hasText: '箱包配饰' }).click()
            selectedRecent = (await page.locator('[data-test="current-category-trigger"] .add-record__chip-text').textContent()).trim()
        }
        check('AC-04', '无一级分类但有最近使用时可经第 4 格选中真实子项',
            recentEntryInFourthColumn && recentGroupIcon === 'clock-o' && selectedRecent === '箱包配饰',
            `入口=${hasRecentEntry}，第4格=${recentEntryInFourthColumn}，图标=${recentGroupIcon}，选中=${selectedRecent}`)

        const incomeResponse = page.waitForResponse(res => res.url().includes('getClassificationList?typeDifference=0'))
        await page.getByRole('tab', { name: '收入' }).click()
        await incomeResponse
        await all.waitFor()
        const singlePrimaryInFourthColumn = await isInFourthColumn()
        check('AC-01', '只有一个一级分类时全部分类仍固定第 4 格', singlePrimaryInFourthColumn,
            `第4格=${singlePrimaryInFourthColumn}`)
        await context.close()
    }
    {
        let brokenThenFixed = true
        const { context, page } = await createCtx(browser, {
            handlers: {
                '/bookkeeping/record/list': route => route.fulfill({
                    status: 200,
                    json: {
                        code: 200,
                        total: 5,
                        rows: [
                            { id: 1, money: 25, payTime: '2026-12-08 12:00:00', remark: '本地键', type: 12, typeDifference: '1', typeObject: { id: 12, typeName: '午餐', typeIcon: 'c-zaowuwancan', typeDifference: '1' } },
                            { id: 2, money: 15, payTime: '2026-12-08 09:00:00', remark: 'Sprite键', type: 21, typeDifference: '1', typeObject: { id: 21, typeName: '地铁', typeIcon: 'c-交通', typeDifference: '1' } },
                            { id: 3, money: 30, payTime: '2026-12-08 08:00:00', remark: '旧键回退', type: 99, typeDifference: '1', typeObject: { id: 99, typeName: '旧餐饮', typeIcon: 'c-can', typeDifference: '1' } },
                            { id: 4, money: 200, payTime: '2026-12-08 07:00:00', remark: '标准转账', type: 0, typeDifference: '2', account: 71, otherAccount: 72, accountObject: { accountName: '工行' }, otherAccountObject: { accountName: '招行' }, typeObject: null },
                            { id: 5, money: 100, payTime: '2026-12-08 06:00:00', remark: '旧转账带图', type: 0, typeDifference: '2', account: 71, otherAccount: 72, accountObject: { accountName: '工行' }, otherAccountObject: { accountName: '招行' }, typeObject: { id: 88, typeName: '还款', typeIcon: 'gift-o', typeDifference: '2' } }
                        ]
                    }
                }),
                '/bookkeeping/classification/getClassificationList': (route, req, url) => {
                    const diff = url.searchParams.get('typeDifference')
                    if (diff === '0') {
                        return route.fulfill({ status: 200, json: { code: 200, data: INCOME_CATS } })
                    }
                    const cats = structuredClone(EXPENSE_CATS)
                    if (!brokenThenFixed) {
                        cats[1].children[4].typeIcon = '/profile/upload/coffee.svg?v=fixed'
                    }
                    return route.fulfill({ status: 200, json: { code: 200, data: cats } })
                }
            }
        })
        await page.goto(`${BASE_URL}/m/bookkeeping/record/add`, { waitUntil: 'networkidle' })
        await page.waitForTimeout(300)

        // 主屏一级分类：餐饮美食(asset)、交通出行(sprite)、居家物业(asset)
        const mainIconKinds = await page.locator('.add-record__category-item .m-data-icon').evaluateAll(els =>
            els.map(e => ({ kind: e.dataset.iconKind, val: e.dataset.iconValue }))
        )
        // 打开全部分类 -> 检查最近使用为 clock-o，进入最近使用验证子项箱包配饰继承服饰购物(c-yifushipin)
        await page.locator('.add-record__category-item--all').click()
        await page.waitForTimeout(200)
        const recentIcon = await page.locator('[data-test="category-sheet"] .add-record__picker-item').first().locator('.m-data-icon').evaluate(e => ({
            kind: e.dataset.iconKind, val: e.dataset.iconValue
        }))
        await page.locator('[data-test="category-sheet"] .add-record__picker-item', { hasText: '最近使用' }).click()
        await page.waitForTimeout(200)
        const recentChildInherited = await page.locator('[data-test="category-sheet"] .add-record__picker-item', { hasText: '箱包配饰' }).locator('.m-data-icon').evaluate(e => ({
            kind: e.dataset.iconKind, val: e.dataset.iconValue
        }))
        await page.locator('[data-test="category-sheet"] .add-record__picker-cancel').click()

        // 进入餐饮美食二级：验证资产、继承一级、Vant、同源 URL、坏图 onerror 自动回落一级
        await page.locator('.add-record__category-item', { hasText: '餐饮美食' }).click()
        await page.waitForTimeout(450)
        const subIcons = await page.locator('[data-test="category-sheet"] .add-record__picker-item').evaluateAll(items =>
            items.map(item => {
                const icon = item.querySelector('.m-data-icon')
                return {
                    name: item.querySelector('.add-record__picker-item-name')?.textContent?.trim(),
                    kind: icon?.dataset.iconKind,
                    val: icon?.dataset.iconValue
                }
            })
        )
        // 验证坏图 onerror 已回退到父级 c-zaowuwancan，并验证换值重置失败态：切收入再切回修复后的支出
        await page.locator('[data-test="category-sheet"] .add-record__picker-cancel').click()
        brokenThenFixed = false
        await page.locator('.add-record__tab-item', { hasText: '收入' }).click()
        await page.waitForTimeout(250)
        await page.locator('.add-record__tab-item', { hasText: '支出' }).click()
        await page.waitForTimeout(250)
        await page.locator('.add-record__category-item', { hasText: '餐饮美食' }).click()
        await page.waitForTimeout(300)
        const fixedIcon = await page.locator('[data-test="category-sheet"] .add-record__picker-item', { hasText: '坏图继承' }).locator('.m-data-icon').evaluate(e => ({
            kind: e.dataset.iconKind, val: e.dataset.iconValue
        }))
        await page.locator('[data-test="category-sheet"] .add-record__picker-cancel').click()

        check('AC-04', '分类宫格/最近使用/二级继承/Vant/URL/坏图降级与换值重置',
            mainIconKinds[0].kind === 'asset' && mainIconKinds[1].kind === 'sprite'
            && recentIcon.kind === 'vant' && recentIcon.val === 'clock-o'
            && recentChildInherited.kind === 'asset' && recentChildInherited.val === 'c-yifushipin'
            && subIcons.some(x => x.name === '晚餐继承' && x.val === 'c-zaowuwancan')
            && subIcons.some(x => x.name === '早餐Vant' && x.kind === 'vant' && x.val === 'gift-o')
            && subIcons.some(x => x.name === '咖啡URL' && x.kind === 'image')
            && subIcons.some(x => x.name === '坏图继承' && x.kind === 'asset' && x.val === 'c-zaowuwancan')
            && fixedIcon.kind === 'image',
            `main=${JSON.stringify(mainIconKinds.slice(0, 2))}, recent=${JSON.stringify(recentIcon)}, fixed=${JSON.stringify(fixedIcon)}`)

        // 检查 /m/bookkeeping 与 /m/bookkeeping/record 的 RecordCard 图标
        await page.goto(`${BASE_URL}/m/bookkeeping/record`, { waitUntil: 'networkidle' })
        await page.waitForTimeout(350)
        const cardIcons = await page.locator('.record-card').evaluateAll(cards =>
            cards.map(c => {
                const icon = c.querySelector('.m-data-icon')
                return {
                    name: c.querySelector('.record-card__name')?.textContent?.trim(),
                    remark: c.querySelector('.record-card__subtitle')?.textContent?.trim(),
                    kind: icon?.dataset.iconKind,
                    val: icon?.dataset.iconValue
                }
            })
        )
        check('AC-04', 'RecordCard 收支资产/Sprite/旧键回退/标准转账/旧转账带图',
            cardIcons.some(c => c.remark === '本地键' && c.kind === 'asset' && c.val === 'c-zaowuwancan')
            && cardIcons.some(c => c.remark === 'Sprite键' && c.kind === 'sprite' && c.val === 'c-交通')
            && cardIcons.some(c => c.remark === '旧键回退' && c.kind === 'vant' && c.val === 'bill-o')
            && cardIcons.some(c => c.remark === '标准转账' && c.kind === 'asset' && c.val === 'c-zhuanzhang')
            && cardIcons.some(c => c.remark === '旧转账带图' && c.kind === 'vant' && c.val === 'gift-o'),
            JSON.stringify(cardIcons))
        await context.close()
    }

    // ==================== AC-05: /m/function 应用图标 ====================
    {
        let menuVersion = 1
        const { context, page } = await createCtx(browser, {
            dark: true,
            handlers: {
                '/system/menu/listByParams': route => {
                    const menus = [
                        { menuId: 101, parentId: 1, parentName: '日常工具', menuName: '家庭药箱', icon: menuVersion === 1 ? 'shield-o' : 'jizhang', appPath: '/pages_life/medicine/index', path: 'medicine' },
                        { menuId: 102, parentId: 1, parentName: '日常工具', menuName: '菜谱库', icon: '/profile/upload/recipe.svg?v=' + menuVersion, appPath: '/pages_life/recipe/index', path: 'recipe' },
                        { menuId: 103, parentId: 1, parentName: '日常工具', menuName: '家庭库存', icon: '#', appPath: '/pages_life/inventory/index', path: 'inventory' },
                        { menuId: 104, parentId: 1, parentName: '日常工具', menuName: '礼物准备', icon: '', appPath: '/pages_life/gift/index', path: 'gift' },
                        { menuId: 201, parentId: 2, parentName: '情侣空间', menuName: '情侣卡券', icon: 'kaquan', appPath: '/pages_life/card/index', path: 'card' },
                        { menuId: 202, parentId: 2, parentName: '情侣空间', menuName: '纪念日', icon: '纪念日', appPath: '/pages_life/commemorationDay/index', path: 'commemorationDay' },
                        { menuId: 203, parentId: 2, parentName: '情侣空间', menuName: '姨妈助手', icon: 'https://invalid.example.test/broken-menu.png', appPath: '/pages_life/menstruation/index', path: 'menstruation' }
                    ]
                    return route.fulfill({ status: 200, json: { code: 200, data: menus } })
                }
            }
        })
        await page.goto(`${BASE_URL}/m/function`, { waitUntil: 'networkidle' })
        await page.waitForTimeout(450)
        const v1Icons = await page.locator('.function-grid__cell').evaluateAll(cells =>
            cells.map(c => {
                const icon = c.querySelector('.m-data-icon')
                return {
                    id: c.dataset.menuId,
                    name: c.querySelector('.function-grid__name')?.textContent?.trim(),
                    kind: icon?.dataset.iconKind,
                    val: icon?.dataset.iconValue,
                    hasEmoji: /[\u{1F300}-\u{1FAFF}]/u.test(c.textContent || '')
                }
            })
        )
        const cacheSaved = await page.evaluate(() => Boolean(localStorage.getItem('bolgMenu')))

        // 换图后刷新即变
        menuVersion = 2
        await page.reload({ waitUntil: 'networkidle' })
        await page.waitForTimeout(350)
        const v2MedIcon = await page.locator('[data-menu-id="101"] .m-data-icon').evaluate(e => ({
            kind: e.dataset.iconKind, val: e.dataset.iconValue
        }))

        // 点击情侣卡券原路由跳转
        await page.locator('[data-menu-id="201"]').click()
        await page.waitForTimeout(300)
        const navigatedPath = new URL(page.url()).pathname

        check('AC-05', '/m/function 普通组与情侣空间数据库图标、无 emoji、回退 apps-o、换图即变与路由跳转',
            v1Icons.every(x => !x.hasEmoji)
            && v1Icons.some(x => x.id === '101' && x.kind === 'vant' && x.val === 'shield-o')
            && v1Icons.some(x => x.id === '102' && x.kind === 'image')
            && v1Icons.some(x => x.id === '103' && x.kind === 'vant' && x.val === 'apps-o')
            && v1Icons.some(x => x.id === '104' && x.kind === 'vant' && x.val === 'apps-o')
            && v1Icons.some(x => x.id === '201' && x.kind === 'asset' && x.val === 'kaquan')
            && v1Icons.some(x => x.id === '202' && x.kind === 'sprite' && x.val === '纪念日')
            && v1Icons.some(x => x.id === '203' && x.kind === 'vant' && x.val === 'apps-o')
            && cacheSaved
            && v2MedIcon.kind === 'asset' && v2MedIcon.val === 'jizhang'
            && navigatedPath === '/m/card',
            `v2Med=${JSON.stringify(v2MedIcon)}, nav=${navigatedPath}, cache=${cacheSaved}`)
        await context.close()
    }

    const passed = results.filter(r => r.pass).length
    console.log(`\nAC-01~05 Summary: ${passed}/${results.length} PASS`)
    if (passed !== results.length) {
        process.exitCode = 1
    }
} finally {
    if (browser) await browser.close()
    vite.kill('SIGTERM')
}
