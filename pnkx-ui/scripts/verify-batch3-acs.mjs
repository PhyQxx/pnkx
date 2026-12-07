import fs from 'node:fs'
import { createRequire } from 'node:module'

const require = createRequire(new URL('../package.json', import.meta.url))
const { chromium } = require('@playwright/test')

const BASE_URL = process.env.BASE_URL || 'http://127.0.0.1:47236'
const DAY = '2026-12-07'
const AVATAR = 'data:image/svg+xml,%3Csvg xmlns=%22http://www.w3.org/2000/svg%22 width=%2240%22 height=%2240%22%3E%3Crect width=%2240%22 height=%2240%22 rx=%2220%22 fill=%22%23DBEAFE%22/%3E%3C/svg%3E'
const COVER_SVG = 'data:image/svg+xml,%3Csvg xmlns=%22http://www.w3.org/2000/svg%22 width=%22320%22 height=%22200%22%3E%3Crect width=%22320%22 height=%22200%22 fill=%22%232563eb%22/%3E%3C/svg%3E'

const results = []
function record(name, pass, detail = '') {
    results.push({ name, pass: Boolean(pass), detail })
    console.log(`[${pass ? 'PASS' : 'FAIL'}] ${name}${detail ? ' — ' + detail : ''}`)
}

function parseRgb(str) {
    const m = String(str || '').match(/rgba?\((\d+),\s*(\d+),\s*(\d+)/i)
    return m ? [Number(m[1]), Number(m[2]), Number(m[3])] : [0, 0, 0]
}
function relLum([r, g, b]) {
    const ch = [r, g, b].map(v => {
        const s = v / 255
        return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4)
    })
    return 0.2126 * ch[0] + 0.7152 * ch[1] + 0.0722 * ch[2]
}
function contrastRatio(fgStr, bgStr) {
    const l1 = relLum(parseRgb(fgStr))
    const l2 = relLum(parseRgb(bgStr))
    const hi = Math.max(l1, l2)
    const lo = Math.min(l1, l2)
    return (hi + 0.05) / (lo + 0.05)
}

const DYNAMIC_ROUTES = [
    {
        path: '/blog', name: 'Blog', component: 'Layout', redirect: 'noRedirect', alwaysShow: true,
        meta: { title: '博客管理', icon: 'documentation' },
        children: [
            { path: 'messageboard', name: 'MessageBoard', component: 'px/blog/messageboard/index', meta: { title: '留言板管理', noCache: true } },
            { path: 'statistics', name: 'Statistics', component: 'px/blog/statistics/index', meta: { title: '数据统计', noCache: true } },
            { path: 'wallpaper', name: 'Wallpaper', component: 'px/life/wallpaper/index', meta: { title: '壁纸管理', noCache: true } },
            { path: 'type', name: 'ArticleType', component: 'px/blog/type/index', meta: { title: '文章分类', noCache: true } },
            { path: 'subscribe', name: 'Subscribe', component: 'px/blog/subscribe/index', meta: { title: '博客订阅', noCache: true } }
        ]
    },
    {
        path: '/love', name: 'Love', component: 'Layout', redirect: 'noRedirect', alwaysShow: true,
        meta: { title: '情侣空间', icon: 'heart' },
        children: [
            { path: 'menstruationAssistant', name: 'MenstruationAssistant', component: 'px/life/menstruationAssistant/index', meta: { title: '姨妈助手', noCache: true } },
            { path: 'gift', name: 'LoveGift', component: 'px/life/gift/index', meta: { title: '礼物准备', noCache: true } }
        ]
    },
    {
        path: '/myapp', name: 'MyApp', component: 'Layout', redirect: 'noRedirect', alwaysShow: true,
        meta: { title: '我的应用', icon: 'app' },
        children: [
            { path: 'book', name: 'MyBook', component: 'px/app/book/index', meta: { title: '我的书城', noCache: true } },
            { path: 'toolsConfig', name: 'ToolsConfig', component: 'system/toolsConfig/index', meta: { title: '工具台', noCache: true } }
        ]
    },
    {
        path: '/mytool', name: 'Mytool', component: 'Layout', redirect: 'noRedirect', alwaysShow: true,
        meta: { title: '生活助手', icon: 'component' },
        children: [
            { path: 'medicine', name: 'Medicine', component: 'px/life/medicine/index', meta: { title: '家庭药箱', noCache: true } },
            { path: 'inventory', name: 'Inventory', component: 'px/life/inventory/index', meta: { title: '家庭库存', noCache: true } }
        ]
    }
]

const CHAPTERS = [
    { id: 1001, bookId: 101, bookTitle: '山月记与冬夜随笔', chapterNo: 1, chapterName: '第一章 雪落之前', wordCount: 2180, content: '第一章示例正文内容。' },
    { id: 1002, bookId: 101, bookTitle: '山月记与冬夜随笔', chapterNo: 2, chapterName: '第二章 寒山与星光', wordCount: 2450, content: '第二章示例正文内容，用于校验护眼底色与键盘翻页。' },
    { id: 1003, bookId: 101, bookTitle: '山月记与冬夜随笔', chapterNo: 3, chapterName: '第三章 炉火余温', wordCount: 1960, content: '第三章示例正文内容。' }
]

const MESSAGES = [
    { id: 301, articleId: '101', content: '<p>这篇排版非常清爽！</p>', authorName: '苏念', nickName: '苏念', avatar: AVATAR, state: '0', ip: '114.242.10.21', country: '中国', province: '北京', city: '北京', createTime: '2026-12-07 11:20:00', messageBoard: '1' },
    { id: 302, articleId: '101', content: '<p>期待后续的移动端分享。</p>', authorName: '陈默', nickName: '陈默', avatar: AVATAR, state: '1', ip: '183.14.32.88', country: '中国', province: '广东', city: '深圳', createTime: '2026-12-06 19:45:00', messageBoard: '1' }
]

async function setupContext(browser, { width = 1440, height = 900, dark = false, forceMode = null, hooks = {} } = {}) {
    const context = await browser.newContext({
        viewport: { width, height },
        deviceScaleFactor: 1,
        timezoneId: 'Asia/Shanghai',
        serviceWorkers: 'block'
    })
    await context.addInitScript(({ dark, forceMode }) => {
        if (sessionStorage.getItem('b3-ac-init')) return
        sessionStorage.setItem('b3-ac-init', '1')
        localStorage.setItem('Admin-Token', 'b3-ac-token')
        localStorage.setItem('App-Theme', dark ? 'dark' : 'light')
        if (forceMode) localStorage.setItem('pnkx-force-mode', forceMode)
        else localStorage.removeItem('pnkx-force-mode')
    }, { dark, forceMode })

    await context.routeWebSocket(/.*/, ws => ws.close())
    await context.route('**/*', async route => {
        const req = route.request()
        const url = new URL(req.url())
        if (url.origin !== BASE_URL) return route.abort()

        let ep = null
        if (url.pathname.startsWith('/dev-api/')) ep = url.pathname.slice('/dev-api'.length)
        else if (url.pathname.startsWith('/prod-api/')) ep = url.pathname.slice('/prod-api'.length)
        if (!ep) return route.continue()

        const respond = (body, status = 200) => route.fulfill({ status, json: Array.isArray(body) ? body : { code: 200, ...body } })
        if (hooks.onApi) {
            const custom = hooks.onApi(ep, req)
            if (custom) return route.fulfill(custom)
        }

        if (ep === '/getInfo') return respond({ roles: ['admin'], permissions: ['*:*:*'], user: { userId: 1, userName: 'linzhou', nickName: '林舟', avatar: AVATAR } })
        if (ep === '/getRouters') return respond({ data: DYNAMIC_ROUTES })
        if (ep === '/system/notice/getUnreadNoticeList') return respond([])
        if (ep === '/system/config/list') return respond({ rows: [{ configId: 10, configKey: 'sys.tools.list', configValue: JSON.stringify([{ id: 'wp', name: '壁纸下载', icon: 'picture', color: '#2563EB', desc: '高清壁纸', type: 'page', target: '/pages_life/wallpaper/index', enabled: true }]) }], total: 1 })
        if (ep.startsWith('/system/config/configKey/ymzq')) return respond({ msg: '28' })
        if (ep.startsWith('/system/config/configKey/ymsc')) return respond({ msg: '5' })
        if (ep.startsWith('/system/config/configKey/ymdqzt')) return respond({ msg: 'zc' })
        if (ep === '/system/dict/data/type/px_statistics_type') return respond({ data: [{ dictLabel: '按月统计', dictValue: '00' }, { dictLabel: '按年统计', dictValue: '01' }] })
        if (ep === '/system/dict/data/type/px_life_menstruation') return respond({ data: [{ dictLabel: '经期追踪', dictValue: 'zc' }] })
        if (ep === '/system/dict/data/type/px_bookkeeping_account_type') return respond({ data: [{ dictLabel: '金融账户', dictValue: 'jrzh' }, { dictLabel: '虚拟账户', dictValue: 'xnzh' }] })
        if (ep.startsWith('/system/dict/data/type/')) return respond({ data: [] })

        // Messages
        if (ep === '/admin/message/getMessageList') return respond({ rows: MESSAGES, total: MESSAGES.length })
        if (ep === '/admin/message/updateMessage') return respond({ data: 1, msg: '操作成功' })

        // Reader
        if (ep.match(/^\/myBook\/chapter\/\d+\/read(?:er)?$/)) {
            const id = Number(ep.split('/')[3])
            const idx = Math.max(0, CHAPTERS.findIndex(c => c.id === id))
            return respond({ data: { chapter: CHAPTERS[idx], previous: CHAPTERS[idx - 1] || null, next: CHAPTERS[idx + 1] || null } })
        }
        if (ep.startsWith('/myBook/progress/')) return respond({ data: true })
        if (ep === '/myBook/list') return respond({ rows: [{ id: 101, title: '山月记与冬夜随笔', author: '中岛敦', status: 'reading', chapterCount: 24, lastReadChapterId: 1002, lastReadChapterName: '第二章 寒山与星光' }], total: 1 })

        // Wallpaper
        if (ep === '/wallpaper/folder/list') return respond({ rows: [{ id: 1, name: '冬日极简风景', wallpaperCount: 12, enabled: 1 }], total: 1 })
        if (ep === '/wallpaper/list') return respond({ rows: [{ id: 11, name: '雪岭微光', url: COVER_SVG, thumbnail: COVER_SVG, folder: 1, likeCount: 42, width: 3840, height: 2160, order: 1, createTime: '2026-12-07 08:00:00' }], total: 1 })

        // Blog statistics
        if (ep === '/admin/statistics/getStatistics') return respond({ data: { visitsNumber: 12480, articleNumber: 86, messageNumber: 245, photoNumber: 312 } })
        if (ep === '/admin/statistics/getLineChart') return respond({ data: [{ date: '12-01', number: 320 }, { date: '12-07', number: 680 }] })
        if (ep === '/admin/statistics/getPieChart') return respond({ data: { articlePieData: [{ typeName: '前端工程', articleNumber: 38 }], picturePieData: [{ name: '冬日旅行', value: 140 }] } })

        // Menstruation
        if (ep === '/myTool/menstruationRecord/list' || ep === '/myTool/menstruationRecord/getPxMenstruationRecordList') {
            return respond({ rows: [
                { id: 1, date: '2026-12-02', type: '0', come: true, mood: 'x-开心', remark: '开始' },
                { id: 2, date: '2026-12-06', type: '1', go: true, mood: 'x-平静', remark: '结束' }
            ], total: 2 })
        }
        if (ep === '/myTool/menstruationRecord/getLastStartDate') return respond({ data: { date: '2026-12-02' } })

        // Gift / Card / Commemoration / WebArticle / Recipe / Meal / Report / Search / Automation / AI
        if (ep === '/giftIdea/list') return respond({ rows: [{ id: 1, name: '羊绒围巾', recipient: '顾宁', commemorationId: 901, commemorationName: '周年纪念日', occurrenceDate: '2026-12-18', budgetAmount: 680, status: 'decided' }], total: 1 })
        if (ep === '/commemorationDay/list') return respond({ rows: [{ id: 901, name: '结婚周年纪念日', date: '2020-09-30 00:00:00', repeat: true }], total: 1 })
        if (ep === '/px/card/getCardByUserId' || ep === '/px/card/list') return respond({ data: [{ id: 1, cardId: 1, title: '周末大餐券', describe: '任选餐厅', cardNumber: 2, money: 200 }], rows: [{ id: 1, title: '周末大餐券', money: 200, number: 2 }], total: 1 })
        if (ep === '/webArticle/list') return respond({ rows: [{ id: 1, title: '暗色护眼配色实践', url: 'https://example.com', summary: '对比度规范', tags: '设计系统', readFlag: '0', starFlag: '1', fetchStatus: '1', aiStatus: '1' }], total: 1 })
        if (ep === '/recipe/list') return respond({ rows: [{ id: 1, title: '番茄牛腩', servings: 3, notes: '小火慢炖' }], total: 1 })
        if (ep === '/mealPlan/week') return respond({ data: [{ id: 1, planDate: DAY, mealType: 3, title: '番茄牛腩', servings: 3 }] })
        if (ep === '/lifeReport/data') return respond({ data: { dateRange: ['2026-12-01', DAY], bookkeeping: { totalExpense: '493.49', recordCount: 12, topTypes: [] }, diary: { count: 3, samples: [] }, todo: { done: 9, undone: 3 } } })
        if (ep === '/automation/rules') return respond({ data: [{ id: 1, name: '临期药箱自动建待办', enabled: true, runCount: 6 }] })
        if (ep === '/aiModel/list') return respond({ data: [{ id: 1, modelName: 'PNKX-Assistant', isDefault: '1' }] })
        if (ep === '/ai/chat/sessions') return respond({ data: [{ lastId: 1, sessionId: 's1', title: '护眼规范核查' }] })
        if (ep === '/ai/chat/messages') return respond({ data: [{ id: 1, role: 'user', content: '暗色阅读器色值' }, { id: 2, role: 'assistant', content: '深蓝灰 `#111824` / `#17202e` / `#dce5f2`' }] })

        // Batch 2 P2 mocks
        if (ep === '/admin/medicine/overview') return respond({ data: { totalCount: 2, expiring30Count: 1, expiredCount: 0, lowStockCount: 1 } })
        if (ep === '/admin/medicine/list') return respond({ rows: [{ id: 501, name: '磷酸奥司他韦颗粒', spec: '15mg*10袋', category: 'antiviral', location: 'living', currentStock: 3, lowStockThreshold: 1, unit: '盒', expiryDate: '2027-01-11', daysLeft: 35, ownerUserName: '林舟', status: '0' }], total: 1 })
        if (ep === '/admin/medicine/members') return respond({ data: [{ userId: 1, nickName: '林舟' }] })
        if (ep === '/admin/inventory/overview') return respond({ data: { totalCount: 2, expiring30Count: 1, expiredCount: 0, lowStockCount: 1 } })
        if (ep === '/admin/inventory/list') return respond({ rows: [{ id: 801, name: '鲜牛奶', category: 'food', location: 'fridge', currentStock: 1, lowStockThreshold: 2, unit: '瓶', expiryDate: '2026-12-12', daysLeft: 5, status: '0' }], total: 1 })
        if (ep === '/bookkeeping/account/list') return respond({ rows: [{ id: 1, accountName: '工商银行储蓄卡', accountType: 'jrzh', balance: 28000, remark: '工资卡' }], total: 1 })

        return respond({ data: [], rows: [], total: 0 })
    })

    const page = await context.newPage()
    await page.clock.install({ time: new Date(DAY + 'T14:00:00+08:00') })
    return { context, page }
}

const browser = await chromium.launch()

try {
    // ================= AC-B3-01: 4 Message & Comment pages =================
    for (const [label, path] of [
        ['messageboard', '/blog/messageboard'],
        ['article-message', '/blog/article/details/message?articleId=101'],
        ['video-message', '/blog/video/message'],
        ['friendlink-message', '/blog/friendlink/message']
    ]) {
        const { context, page } = await setupContext(browser, { width: 768, height: 900, dark: false })
        await page.goto(`${BASE_URL}${path}`, { waitUntil: 'networkidle' })
        await page.waitForTimeout(500)
        const check = await page.evaluate(() => {
            const text = document.body.innerText
            const hasReject = text.includes('驳回') || text.includes('通知作者')
            const hasReview = text.includes('查阅')
            const hasDelete = text.includes('删除')
            const table = document.querySelector('.el-table')
            const tableRect = table?.getBoundingClientRect()
            const cols = Array.from(document.querySelectorAll('.el-table__header colgroup col'))
            const colSum = cols.reduce((s, c) => s + (parseFloat(c.getAttribute('width') || '0') || 0), 0)
            const hiddenDisplayNoneCols = Array.from(document.querySelectorAll('.el-table__header th')).filter(th => getComputedStyle(th).display === 'none').length
            const ratio = tableRect && tableRect.width ? colSum / tableRect.width : 0
            // Check action buttons not clipped
            const actionCell = document.querySelector('.el-table__body tr td:last-child')
            const cellRect = actionCell?.getBoundingClientRect()
            const btns = Array.from(actionCell?.querySelectorAll('button') || [])
            const clipped = btns.some(b => {
                const r = b.getBoundingClientRect()
                return cellRect && (r.right > cellRect.right + 1 || r.left < cellRect.left - 1)
            })
            return { hasReject, hasReview, hasDelete, ratio: Number(ratio.toFixed(3)), hiddenDisplayNoneCols, clipped, btnCount: btns.length }
        })
        record(`AC-B3-01 [${label}] read/delete-only & 768 table`,
            !check.hasReject && check.hasReview && check.hasDelete && check.ratio >= 0.95 && check.hiddenDisplayNoneCols === 0 && !check.clipped,
            JSON.stringify(check))

        // Test delete double-confirm on messageboard
        if (label === 'messageboard') {
            await page.locator('.row-actions button', { hasText: '删除' }).first().click()
            await page.waitForTimeout(300)
            const confirmVisible = await page.locator('.el-message-box').isVisible()
            if (confirmVisible) {
                await page.locator('.el-message-box__btns button', { hasText: '取消' }).click()
                await page.waitForTimeout(200)
            }
            const rowsStillThere = await page.locator('.el-table__body tr').count()
            record('AC-B3-01 [messageboard] delete double-confirm & cancel keeps row',
                confirmVisible && rowsStillThere >= 2,
                `confirmVisible=${confirmVisible}, rowsAfterCancel=${rowsStillThere}`)
        }
        await context.close()
    }

    // ================= AC-B3-02: PC & Mobile Reader Eye-care + Keyboard + Progress + Focus de-hardcode =================
    {
        // PC Reader Light
        const { context: cL, page: pL } = await setupContext(browser, { width: 1440, height: 900, dark: false })
        await pL.goto(`${BASE_URL}/myapp/book/reader/1002`, { waitUntil: 'networkidle' })
        await pL.waitForTimeout(400)
        const lightMetric = await pL.evaluate(() => {
            const pageEl = document.querySelector('.reader-page')
            const paperEl = document.querySelector('.reader-paper')
            const contentEl = document.querySelector('.chapter-content')
            return {
                bg: pageEl ? getComputedStyle(pageEl).backgroundColor : "",
                surface: paperEl ? getComputedStyle(paperEl).backgroundColor : "",
                text: contentEl ? getComputedStyle(contentEl).color : ""
            }
        })
        const cLight = contrastRatio(lightMetric.text, lightMetric.surface)
        record('AC-B3-02 [PC Reader Light] warm paper token & contrast',
            lightMetric.bg === 'rgb(247, 244, 236)' && lightMetric.surface === 'rgb(255, 253, 248)' && cLight >= 4.5,
            `bg=${lightMetric.bg}, surface=${lightMetric.surface}, contrast=${cLight.toFixed(2)}`)
        await cL.close()

        // PC Reader Dark + ArrowRight / ArrowLeft + Progress API
        const progressHits = []
        const { context: cD, page: pD } = await setupContext(browser, {
            width: 1440, height: 900, dark: true,
            hooks: {
                onApi(ep) {
                    if (ep.startsWith('/myBook/progress/')) progressHits.push(ep)
                    return null
                }
            }
        })
        await pD.goto(`${BASE_URL}/myapp/book/reader/1002`, { waitUntil: 'networkidle' })
        await pD.waitForTimeout(400)
        const darkMetric = await pD.evaluate(() => {
            const pageEl = document.querySelector('.reader-page')
            const paperEl = document.querySelector('.reader-paper')
            const contentEl = document.querySelector('.chapter-content')
            return {
                bg: pageEl ? getComputedStyle(pageEl).backgroundColor : "",
                surface: paperEl ? getComputedStyle(paperEl).backgroundColor : "",
                text: contentEl ? getComputedStyle(contentEl).color : ""
            }
        })
        const cDark = contrastRatio(darkMetric.text, darkMetric.surface)
        record('AC-B3-02 [PC Reader Dark] deep blue-gray eye-care token & contrast',
            darkMetric.bg === 'rgb(17, 24, 36)' && darkMetric.surface === 'rgb(23, 32, 46)' && darkMetric.text === 'rgb(220, 229, 242)' && cDark >= 4.5,
            `bg=${darkMetric.bg}, surface=${darkMetric.surface}, text=${darkMetric.text}, contrast=${cDark.toFixed(2)}`)

        await pD.keyboard.press('ArrowRight')
        await pD.waitForTimeout(500)
        const urlAfterRight = pD.url()
        await pD.keyboard.press('ArrowLeft')
        await pD.waitForTimeout(500)
        const urlAfterLeft = pD.url()
        record('AC-B3-02 [PC Reader] keyboard ArrowRight/ArrowLeft & progress save',
            urlAfterRight.endsWith('/1003') && urlAfterLeft.endsWith('/1002') && progressHits.length >= 2,
            `afterRight=${urlAfterRight.split('/').pop()}, afterLeft=${urlAfterLeft.split('/').pop()}, progressHits=${progressHits.length}`)
        await cD.close()
    }

    {
        // Mobile Reader Dark & Progress
        const mProgressHits = []
        const { context, page } = await setupContext(browser, {
            width: 390, height: 844, dark: true,
            hooks: {
                onApi(ep) {
                    if (ep.startsWith('/myBook/progress/')) mProgressHits.push(ep)
                    return null
                }
            }
        })
        await page.goto(`${BASE_URL}/m/book/reader?chapterId=1002`, { waitUntil: 'networkidle' })
        await page.waitForTimeout(500)
        const mDark = await page.evaluate(() => {
            const root = document.querySelector('.m-book-reader')
            const paper = document.querySelector('.reader-paper')
            const text = document.querySelector('.reader-inner__content')
            return {
                bg: root ? getComputedStyle(root).backgroundColor : "",
                surface: paper ? getComputedStyle(paper).backgroundColor : "",
                text: text ? getComputedStyle(text).color : "",
                overflow: document.documentElement.scrollWidth > window.innerWidth + 1
            }
        })
        const cMDark = contrastRatio(mDark.text, mDark.surface)
        record('AC-B3-02 [Mobile Reader Dark] eye-care dark bg, contrast & progress save',
            mDark.bg === 'rgb(17, 24, 36)' && mDark.surface === 'rgb(23, 32, 46)' && cMDark >= 4.5 && !mDark.overflow && mProgressHits.length >= 1,
            `bg=${mDark.bg}, surface=${mDark.surface}, contrast=${cMDark.toFixed(2)}, progressHits=${mProgressHits.length}`)
        await context.close()
    }

    {
        // Focus de-hardcode: PC toolsConfig & wallpaper in dark mode
        for (const [label, path, sel] of [
            ['toolsConfig-dark', '/myapp/toolsConfig', '.tools-config-page'],
            ['wallpaper-dark', '/blog/wallpaper', '.wallpaper-page']
        ]) {
            const { context, page } = await setupContext(browser, { width: 1440, height: 900, dark: true })
            await page.goto(`${BASE_URL}${path}`, { waitUntil: 'networkidle' })
            await page.waitForTimeout(500)
            const bg = await page.evaluate(s => (() => { const el = document.querySelector(s); return el ? getComputedStyle(el).backgroundColor : ""; })(), sel)
            const lum = relLum(parseRgb(bg))
            record(`AC-B3-02 [${label}] Direction C dark background`, lum < 0.08, `bg=${bg}, lum=${lum.toFixed(4)}`)
            await context.close()
        }
    }

    // ================= AC-B3-03: Menstruation Legend (color + label + solid/dashed/star) & Blog 8 Tabs =================
    {
        const { context, page } = await setupContext(browser, { width: 1440, height: 900, dark: true })
        await page.goto(`${BASE_URL}/love/menstruationAssistant`, { waitUntil: 'networkidle' })
        await page.waitForTimeout(500)
        const mInfo = await page.evaluate(() => {
            const legendText = document.querySelector('.menstruation-legend')?.innerText || ''
            const actualSwatch = document.querySelector('.legend-swatch--actual')
            const estSwatch = document.querySelector('.legend-swatch--estimate')
            const star = document.querySelector('.legend-star')?.innerText?.trim()
            const textColor = (() => { const el = document.querySelector('.menstruation-legend'); return el ? getComputedStyle(el).color : ''; })()
            const bgColor = (() => { const el = document.querySelector('.menstruation-legend'); return el ? getComputedStyle(el).backgroundColor : ''; })()
            return {
                legendText,
                actualBorder: actualSwatch ? getComputedStyle(actualSwatch).borderStyle : '',
                estBorder: estSwatch ? getComputedStyle(estSwatch).borderStyle : '',
                star,
                textColor,
                bgColor
            }
        })
        const cLegend = contrastRatio(mInfo.textColor, mInfo.bgColor)
        record('AC-B3-03 [PC Menstruation] 3-way legend (solid/dashed/★) & dark contrast',
            mInfo.actualBorder === 'solid' && mInfo.estBorder === 'dashed' && mInfo.star === '★' && cLegend >= 4.5,
            `actual=${mInfo.actualBorder}, est=${mInfo.estBorder}, star=${mInfo.star}, contrast=${cLegend.toFixed(2)}`)
        await context.close()
    }

    {
        const { context, page } = await setupContext(browser, { width: 768, height: 900, dark: true })
        await page.goto(`${BASE_URL}/blog/statistics`, { waitUntil: 'networkidle' })
        await page.waitForTimeout(700)
        const statsInfo = await page.evaluate(() => {
            const tabs = Array.from(document.querySelectorAll('.statistics-tabs .el-tabs__item')).map(e => e.textContent?.trim())
            const canvases = Array.from(document.querySelectorAll('canvas')).map(c => ({ w: c.width, h: c.height }))
            const kpiBg = (() => { const el = document.querySelector('.card-panel'); return el ? getComputedStyle(el).backgroundColor : ''; })()
            const overflow = document.documentElement.scrollWidth > window.innerWidth + 1
            return { tabCount: tabs.length, canvasCount: canvases.filter(c => c.w > 0 && c.h > 0).length, kpiBg, overflow }
        })
        record('AC-B3-03 [PC Blog Statistics] 8 tabs 768 + dark KPI + ECharts canvas',
            statsInfo.tabCount === 8 && statsInfo.canvasCount >= 1 && statsInfo.kpiBg === 'rgb(21, 31, 46)' && !statsInfo.overflow,
            JSON.stringify(statsInfo))
        await context.close()
    }

    // ================= AC-B3-03 Mobile: 390 zero overflow + 768 ?force=mobile <= 680px + /m/menstruation legend =================
    const mobileCorePaths = [
        '/m/ai/chat', '/m/menstruation', '/m/gift', '/m/card', '/m/commemoration-day',
        '/m/book', '/m/web-article', '/m/recipe', '/m/meal-plan', '/m/report',
        '/m/search', '/m/automation', '/m/life-manager'
    ]
    for (const mp of mobileCorePaths) {
        const { context: c390, page: p390 } = await setupContext(browser, { width: 390, height: 844, dark: true })
        await p390.goto(`${BASE_URL}${mp}`, { waitUntil: 'networkidle' })
        await p390.waitForTimeout(450)
        const m390 = await p390.evaluate(() => {
            const overflow = document.documentElement.scrollWidth > window.innerWidth + 1
            const hasLegend = !!document.querySelector('.mc-legend')
            return { overflow, scrollWidth: document.documentElement.scrollWidth, hasLegend }
        })
        record(`AC-B3-03 [Mobile 390 Dark ${mp}] zero overflow`, !m390.overflow && (mp !== '/m/menstruation' || m390.hasLegend), JSON.stringify(m390))
        await c390.close()
    }

    for (const mp of ['/m/ai/chat', '/m/gift', '/m/commemoration-day', '/m/book', '/m/web-article']) {
        const { context: c768, page: p768 } = await setupContext(browser, { width: 768, height: 900, dark: true, forceMode: 'mobile' })
        await p768.goto(`${BASE_URL}${mp}?force=mobile`, { waitUntil: 'networkidle' })
        await p768.waitForTimeout(450)
        const m768 = await p768.evaluate(() => {
            const main = document.querySelector('.m-app__main')
            const w = main ? Math.round(main.getBoundingClientRect().width) : 0
            const overflow = document.documentElement.scrollWidth > window.innerWidth + 1
            return { mainWidth: w, overflow }
        })
        record(`AC-B3-03 [Mobile 768 ?force=mobile ${mp}] <=680px centered`, m768.mainWidth > 0 && m768.mainWidth <= 680 && !m768.overflow, JSON.stringify(m768))
        await c768.close()
    }

    // ================= Batch 2 P2 Fixes Verification =================
    for (const [label, path] of [['medicine', '/mytool/medicine'], ['inventory', '/mytool/inventory']]) {
        const { context, page } = await setupContext(browser, { width: 768, height: 900, dark: false })
        await page.goto(`${BASE_URL}${path}`, { waitUntil: 'networkidle' })
        await page.waitForTimeout(500)
        const p2 = await page.evaluate(() => {
            const cell = document.querySelector('.el-table__body tr td:last-child')
            const cellRect = cell?.getBoundingClientRect()
            const btns = Array.from(cell?.querySelectorAll('button') || [])
            const rightMargin = cellRect && btns.length ? Math.round(cellRect.right - Math.max(...btns.map(b => b.getBoundingClientRect().right))) : -99
            return { cellWidth: Math.round(cellRect?.width || 0), btnCount: btns.length, rightMargin }
        })
        record(`Batch2-P2-1 [${label} 768] action col >=208px & zero right clipping`,
            p2.cellWidth >= 208 && p2.btnCount === 3 && p2.rightMargin >= 4,
            JSON.stringify(p2))
        await context.close()
    }

    {
        const { context, page } = await setupContext(browser, { width: 390, height: 844, dark: true })
        await page.goto(`${BASE_URL}/m/bookkeeping/account`, { waitUntil: 'networkidle' })
        await page.waitForTimeout(500)
        const acc = await page.evaluate(() => {
            const card = document.querySelector('.account-total')
            const num = document.querySelector('.account-total__number')
            return {
                bgImage: card ? getComputedStyle(card).backgroundImage : "",
                bg: card ? getComputedStyle(card).backgroundColor : "",
                fg: num ? getComputedStyle(num).color : ""
            }
        })
        const cAcc = contrastRatio(acc.fg, acc.bg)
        record('Batch2-P2-2 [/m/bookkeeping/account dark] high-contrast surface card',
            acc.bgImage === 'none' && acc.bg === 'rgb(21, 31, 46)' && cAcc >= 4.5,
            `bg=${acc.bg}, fg=${acc.fg}, contrast=${cAcc.toFixed(2)}`)
        await context.close()
    }

    const passed = results.filter(r => r.pass).length
    console.log(`\nSUMMARY: ${passed}/${results.length} PASSED`)
    if (passed !== results.length) process.exitCode = 1
} finally {
    await browser.close()
}
