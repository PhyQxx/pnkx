import test from 'node:test'
import assert from 'node:assert/strict'
import { readdirSync, readFileSync } from 'node:fs'
import { VANT_ICON_LIST, VANT_ICON_NAMES } from '../../src/mobile/utils/vantIcons.js'
import {
    createIconResolver,
    getCategoryIconSpec,
    getMenuAppIconSpec,
    getRecordCardIconSpec,
    isRecentCategoryGroup,
    normalizeIconInput,
    resolveSafeImageUrl
} from '../../src/mobile/utils/iconResolver.js'

const mobileSvgDir = new URL('../../src/mobile/assets/svg/', import.meta.url)
const pcSvgDir = new URL('../../src/assets/icons/svg/', import.meta.url)
const vantIconCss = new URL('../../node_modules/vant/es/icon/index.css', import.meta.url)

const mobileSvgSet = new Set(
    readdirSync(mobileSvgDir).filter(f => f.endsWith('.svg')).map(f => f.replace(/\.svg$/, ''))
)
const pcSvgSet = new Set(
    readdirSync(pcSvgDir).filter(f => f.endsWith('.svg')).map(f => f.replace(/\.svg$/, ''))
)

const resolver = createIconResolver({
    mobileIconUrl: name => {
        const key = String(name || '').replace(/\.svg$/i, '')
        return mobileSvgSet.has(key) ? `/assets/${key}.svg` : ''
    },
    spriteNames: pcSvgSet,
    vantIconNames: VANT_ICON_NAMES,
    apiBase: '/dev-api',
    allowHttp: false
})

const devResolver = createIconResolver({
    mobileIconUrl: name => {
        const key = String(name || '').replace(/\.svg$/i, '')
        return mobileSvgSet.has(key) ? `/assets/${key}.svg` : ''
    },
    spriteNames: pcSvgSet,
    vantIconNames: VANT_ICON_NAMES,
    apiBase: '/dev-api',
    allowHttp: true
})

test('VANT_ICON_NAMES 与已安装 vant/es/icon/index.css 完全一致', () => {
    const css = readFileSync(vantIconCss, 'utf8')
    const installed = [...new Set([...css.matchAll(/\.van-icon-([a-z0-9-]+):before\{/g)].map(m => m[1]))].sort()
    assert.deepEqual([...VANT_ICON_LIST], installed)
    assert.equal(VANT_ICON_NAMES.has('gift-o'), true)
    assert.equal(VANT_ICON_NAMES.has('apps-o'), true)
    assert.equal(VANT_ICON_NAMES.has('bill-o'), true)
    assert.equal(VANT_ICON_NAMES.has('clock-o'), true)
    assert.equal(VANT_ICON_NAMES.has('exchange'), true)
    assert.equal(VANT_ICON_NAMES.has('not-a-real-vant-icon'), false)
})

test('输入清理：首尾空格清理、空值与 # 返回空串', () => {
    assert.equal(normalizeIconInput('  c-jiaotong  '), 'c-jiaotong')
    assert.equal(normalizeIconInput(''), '')
    assert.equal(normalizeIconInput('   '), '')
    assert.equal(normalizeIconInput('#'), '')
    assert.equal(normalizeIconInput(' # '), '')
    assert.equal(normalizeIconInput(null), '')
    assert.equal(normalizeIconInput(undefined), '')
    assert.equal(normalizeIconInput(123), '')
})

test('优先级 1：移动端业务 SVG 资源（支持 .svg 后缀）与 PC SVG sprite 注册表', () => {
    assert.deepEqual(resolver.resolveSingle('c-jiaotong'), {
        kind: 'asset',
        src: '/assets/c-jiaotong.svg',
        key: 'c-jiaotong'
    })
    assert.deepEqual(resolver.resolveSingle('  c-gongzi.svg  '), {
        kind: 'asset',
        src: '/assets/c-gongzi.svg',
        key: 'c-gongzi'
    })
    // 仅在 PC SVG sprite 中登记的中文键
    assert.deepEqual(resolver.resolveSingle('c-交通'), {
        kind: 'sprite',
        symbolId: '#icon-c-交通',
        key: 'c-交通'
    })
    assert.deepEqual(resolver.resolveSingle('纪念日.svg'), {
        kind: 'sprite',
        symbolId: '#icon-纪念日',
        key: '纪念日'
    })
    // 键名冲突（star 同时存在于移动端 SVG、PC sprite 与 Vant）时已登记业务资源优先
    assert.equal(VANT_ICON_NAMES.has('star'), true)
    assert.equal(mobileSvgSet.has('star'), true)
    assert.equal(resolver.resolveSingle('star').kind, 'asset')
})

test('优先级 2：已安装 Vant 图标名校验，杜绝未知名称渲染空白字形', () => {
    assert.deepEqual(resolver.resolveSingle('gift-o'), {
        kind: 'vant',
        name: 'gift-o',
        key: 'gift-o'
    })
    assert.deepEqual(resolver.resolveSingle('  apps-o  '), {
        kind: 'vant',
        name: 'apps-o',
        key: 'apps-o'
    })
    assert.deepEqual(resolver.resolveSingle('exchange'), {
        kind: 'vant',
        name: 'exchange',
        key: 'exchange'
    })
    // 未知图标名及未打包旧键 c-can / c-gouwu 不被误认为 Vant 图标
    assert.equal(resolver.resolveSingle('unknown-vant-icon'), null)
    assert.equal(resolver.resolveSingle('c-can'), null)
    assert.equal(resolver.resolveSingle('c-gouwu'), null)
})

test('优先级 3：图片 URL 协议安全与同源上传路径补全', () => {
    assert.equal(
        resolveSafeImageUrl('https://cdn.example.com/icon.png?v=2&size=48'),
        'https://cdn.example.com/icon.png?v=2&size=48'
    )
    // 生产默认禁止 http://，开发期允许
    assert.equal(resolveSafeImageUrl('http://localhost:8068/profile/upload/a.png', { allowHttp: false }), '')
    assert.equal(
        resolveSafeImageUrl('http://localhost:8068/profile/upload/a.png', { allowHttp: true }),
        'http://localhost:8068/profile/upload/a.png'
    )
    assert.equal(devResolver.resolveSingle('http://localhost:8068/profile/upload/a.png').kind, 'image')

    // 同源上传路径自动补全 apiBase，不重复加前缀
    assert.equal(
        resolveSafeImageUrl('/profile/upload/2026/a.png?v=1', { apiBase: '/dev-api' }),
        '/dev-api/profile/upload/2026/a.png?v=1'
    )
    assert.equal(
        resolveSafeImageUrl('/dev-api/profile/upload/2026/a.png', { apiBase: '/dev-api' }),
        '/dev-api/profile/upload/2026/a.png'
    )
    assert.equal(
        resolveSafeImageUrl('/static/custom-icon.webp', { apiBase: '/dev-api' }),
        '/static/custom-icon.webp'
    )

    // 非法协议与非图片路径一律拒绝
    for (const unsafe of [
        'javascript:alert(1)',
        'JAVASCRIPT:void(0)',
        'data:image/svg+xml,<svg/>',
        'blob:https://example.com/123',
        'vbscript:msgbox(1)',
        'file:///etc/passwd',
        '//evil.example.com/icon.png',
        '/system/user',
        'relative/no-leading-slash.png'
    ]) {
        assert.equal(resolveSafeImageUrl(unsafe, { apiBase: '/dev-api', allowHttp: true }), '', `should reject ${unsafe}`)
        assert.equal(devResolver.resolveSingle(unsafe), null, `resolver should reject ${unsafe}`)
    }
})

test('优先级 4：候选链去重、逐级降级与字段回退', () => {
    // 二级缺失继承一级，再缺失回退 bill-o
    const chain1 = resolver.resolveChain(['', 'c-zaowuwancan'], 'bill-o')
    assert.equal(chain1[0].kind, 'asset')
    assert.equal(chain1[0].key, 'c-zaowuwancan')
    assert.equal(chain1.at(-1).name, 'bill-o')
    assert.equal(chain1.at(-1).isFallback, true)

    // 二级为外部图片 URL，加载失败可降级到一级再降级到 bill-o
    const chain2 = resolver.resolveChain(['https://cdn.example.com/bad.png', 'c-jiaotong'], 'bill-o')
    assert.deepEqual(chain2.map(x => x.kind), ['image', 'asset', 'vant'])
    assert.equal(chain2[1].key, 'c-jiaotong')
    assert.equal(chain2[2].name, 'bill-o')

    // 空/非法直接回退
    assert.deepEqual(resolver.resolve('#', 'apps-o'), {
        kind: 'vant',
        name: 'apps-o',
        key: 'apps-o',
        isFallback: true
    })
})

test('业务域辅助函数：最近使用分组、记账分类、RecordCard 转账、生活助手菜单', () => {
    const recent = { id: null, typeName: '最近使用', typeIcon: '最近', children: [] }
    assert.equal(isRecentCategoryGroup(recent), true)
    assert.deepEqual(getCategoryIconSpec(recent), {
        icon: 'clock-o',
        fallbackIcon: '',
        defaultVant: 'clock-o'
    })

    const parent = { id: 10, typeName: '餐饮', typeIcon: 'c-zaowuwancan' }
    const childNoIcon = { id: 12, typeParentId: 10, typeName: '晚餐', typeIcon: '' }
    assert.deepEqual(getCategoryIconSpec(childNoIcon, parent), {
        icon: '',
        fallbackIcon: 'c-zaowuwancan',
        defaultVant: 'bill-o'
    })

    // 标准转账 type=0 无 typeObject -> c-zhuanzhang -> exchange
    assert.deepEqual(getRecordCardIconSpec({ type: 0, typeObject: null }, true), {
        icon: 'c-zhuanzhang',
        fallbackIcon: '',
        defaultVant: 'exchange'
    })
    assert.equal(resolver.resolve('c-zhuanzhang', 'exchange').kind, 'asset')

    // 旧转账若实际带有效 typeObject.typeIcon -> 优先 typeIcon，其次 c-zhuanzhang，最后 exchange
    assert.deepEqual(getRecordCardIconSpec({ type: 0, typeObject: { typeIcon: 'gift-o' } }, true), {
        icon: 'gift-o',
        fallbackIcon: 'c-zhuanzhang',
        defaultVant: 'exchange'
    })

    // 普通收支 RecordCard
    assert.deepEqual(getRecordCardIconSpec({ typeObject: { typeIcon: 'c-can' } }, false), {
        icon: 'c-can',
        fallbackIcon: '',
        defaultVant: 'bill-o'
    })
    assert.equal(resolver.resolve('c-can', 'bill-o').name, 'bill-o')

    // /m/function 菜单图标
    assert.deepEqual(getMenuAppIconSpec({ menuId: 201, icon: 'kaquan' }), {
        icon: 'kaquan',
        fallbackIcon: '',
        defaultVant: 'apps-o'
    })
})
