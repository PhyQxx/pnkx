/**
 * 移动端数据化图标解析核心（纯函数，无 Vite 依赖，可直接用于 Node 单元测试）
 *
 * 解析优先级（严格按序）：
 * 1. 现有资源键：移动端打包业务 SVG（iconUrl，支持 .svg 后缀）→ PC SVG sprite 注册表（virtual:svg-icons-names）
 *    键名冲突时，已登记业务资源优先。
 * 2. 已安装 Vant 图标名：经真实 VANT_ICON_NAMES 集合校验后按 van-icon 渲染，杜绝空白字形。
 * 3. 安全图片 URL：https://、开发环境（或 HTTP 本机）http://、同源明确图片/上传路径（如 /profile/upload/...）。
 * 4. 回退与容错：空值、#、未知名称、非法协议、加载失败均回落到候选链下一项或字段默认 Vant 图标。
 */
import { VANT_ICON_NAMES } from './vantIcons.js'

const IMAGE_PATH_PREFIXES = [
    '/profile/',
    '/upload/',
    '/dev-api/',
    '/prod-api/',
    '/static/',
    '/images/',
    '/img/'
]

const IMAGE_EXT_RE = /\.(png|jpe?g|webp|gif|svg|avif|ico)$/i
const DUMMY_ORIGIN = 'https://pnkx.local'

function hasUnsafeControlOrBackslash(str) {
    for (let i = 0; i < str.length; i += 1) {
        const code = str.charCodeAt(i)
        if (code <= 0x1f || code === 0x7f || code === 0x5c) {
            return true
        }
    }
    return false
}

/**
 * 清理字符串首尾空格；非字符串或空串/'#' 返回空串
 */
export function normalizeIconInput(raw) {
    if (typeof raw !== 'string') return ''
    const trimmed = raw.trim()
    if (!trimmed || trimmed === '#') return ''
    return trimmed
}

/**
 * 校验并解析安全图片 URL（绝对 https / 开发期 http / 同源图片路径）
 * 非法协议（javascript:/data:/blob:/vbscript:/file:）、协议相对路径（//...）均拒绝。
 */
export function resolveSafeImageUrl(raw, { apiBase = '', allowHttp = false } = {}) {
    const trimmed = normalizeIconInput(raw)
    if (!trimmed || hasUnsafeControlOrBackslash(trimmed)) return ''

    // 明确拒绝协议相对路径（//host/...）
    if (trimmed.startsWith('//')) return ''

    // 同源路径（必须以单斜杠开头）
    if (trimmed.startsWith('/')) {
        let parsed
        try {
            parsed = new URL(trimmed, DUMMY_ORIGIN)
        } catch {
            return ''
        }
        if (parsed.origin !== DUMMY_ORIGIN) return ''
        const pathname = parsed.pathname || ''
        const hasAllowedPrefix = IMAGE_PATH_PREFIXES.some(prefix => pathname.startsWith(prefix))
        const hasImageExt = IMAGE_EXT_RE.test(pathname)
        if (!hasAllowedPrefix && !hasImageExt) return ''

        const cleanBase = typeof apiBase === 'string' ? apiBase.replace(/\/+$/, '') : ''
        // 沿用项目上传资源基址及代理规则：/profile/... 在配置了 API 基址时自动补齐前缀
        if (cleanBase && pathname.startsWith('/profile/') && !pathname.startsWith(cleanBase + '/')) {
            return `${cleanBase}${pathname}${parsed.search}${parsed.hash}`
        }
        return `${pathname}${parsed.search}${parsed.hash}`
    }

    // 绝对 URL：必须包含 scheme
    if (!/^[a-zA-Z][a-zA-Z0-9+.-]*:/.test(trimmed)) return ''

    let parsed
    try {
        parsed = new URL(trimmed)
    } catch {
        return ''
    }

    if (parsed.protocol === 'https:') {
        return parsed.href
    }
    if (parsed.protocol === 'http:' && allowHttp) {
        return parsed.href
    }
    return ''
}

/**
 * 判断输入是否可能为资源键（排除含路径分隔符或协议冒号的字符串）
 */
function toAssetKey(trimmed) {
    if (!trimmed || trimmed.includes('/') || trimmed.includes(':') || trimmed.includes('?')) {
        return ''
    }
    return trimmed.replace(/\.svg$/i, '')
}

/**
 * 构建解析器实例
 */
export function createIconResolver({
    mobileIconUrl = () => '',
    spriteNames = new Set(),
    vantIconNames = VANT_ICON_NAMES,
    apiBase = '',
    allowHttp = false
} = {}) {
    const spriteSet = spriteNames instanceof Set ? spriteNames : new Set(spriteNames || [])
    const vantSet = vantIconNames instanceof Set ? vantIconNames : new Set(vantIconNames || [])

    /**
     * 解析单个图标字符串，未命中返回 null
     */
    function resolveSingle(raw) {
        const trimmed = normalizeIconInput(raw)
        if (!trimmed) return null

        // 1. 现有资源键：已登记移动端业务 SVG 优先，其次 PC SVG sprite 注册表
        const key = toAssetKey(trimmed)
        if (key) {
            const assetSrc = mobileIconUrl(trimmed) || mobileIconUrl(key)
            if (assetSrc) {
                return { kind: 'asset', src: assetSrc, key }
            }
            if (spriteSet.has(key)) {
                return { kind: 'sprite', symbolId: `#icon-${key}`, key }
            }
        }

        // 2. 已安装 Vant 图标名（经真实集合校验）
        if (vantSet.has(trimmed)) {
            return { kind: 'vant', name: trimmed, key: trimmed }
        }

        // 3. 图片 URL（协议安全校验）
        const imageSrc = resolveSafeImageUrl(trimmed, { apiBase, allowHttp })
        if (imageSrc) {
            return { kind: 'image', src: imageSrc, key: imageSrc }
        }

        return null
    }

    /**
     * 解析有序候选链，并以保证可用的 defaultVant 兜底。
     * 用于渲染与 <img> onerror 逐级降级。
     */
    function resolveChain(candidates, defaultVant = 'bill-o') {
        const list = Array.isArray(candidates) ? candidates : [candidates]
        const resolved = []
        const seen = new Set()

        for (const candidate of list) {
            const desc = resolveSingle(candidate)
            if (!desc) continue
            const sig = `${desc.kind}:${desc.src || desc.symbolId || desc.name}`
            if (!seen.has(sig)) {
                seen.add(sig)
                resolved.push(desc)
            }
        }

        const safeDefault = vantSet.has(defaultVant) ? defaultVant : 'apps-o'
        const defaultSig = `vant:${safeDefault}`
        if (!seen.has(defaultSig)) {
            resolved.push({ kind: 'vant', name: safeDefault, key: safeDefault, isFallback: true })
        }

        return resolved
    }

    function resolve(raw, defaultVant = 'bill-o') {
        return resolveChain([raw], defaultVant)[0]
    }

    return {
        resolveSingle,
        resolveChain,
        resolve
    }
}

/**
 * 判断是否为后端合成的「最近使用」分组节点
 */
export function isRecentCategoryGroup(item) {
    if (!item || typeof item !== 'object') return false
    const noId = item.id === null || item.id === undefined || item.id === ''
    return noId && item.typeName === '最近使用'
}

/**
 * 记账分类图标候选链：自身 typeIcon -> 真实一级 typeIcon -> 默认 bill-o
 */
export function getCategoryIconSpec(node, parentNode = null) {
    if (isRecentCategoryGroup(node)) {
        return { icon: 'clock-o', fallbackIcon: '', defaultVant: 'clock-o' }
    }
    const primary = (node && node.typeIcon) || ''
    const parent = (parentNode && !isRecentCategoryGroup(parentNode) && parentNode.typeIcon) || ''
    return {
        icon: primary,
        fallbackIcon: parent && parent !== primary ? parent : '',
        defaultVant: 'bill-o'
    }
}

/**
 * 记账流水 RecordCard 图标候选链：
 * - 普通收支：record.typeObject.typeIcon -> bill-o
 * - 转账（type=0 / typeDifference='2'）：若旧记录带有效 typeObject.typeIcon 优先，其次 c-zhuanzhang，最后 exchange
 */
export function getRecordCardIconSpec(record, isTransfer = false) {
    const typeIcon = (record && record.typeObject && record.typeObject.typeIcon) || ''
    if (isTransfer) {
        return {
            icon: typeIcon || 'c-zhuanzhang',
            fallbackIcon: typeIcon ? 'c-zhuanzhang' : '',
            defaultVant: 'exchange'
        }
    }
    return {
        icon: typeIcon,
        fallbackIcon: '',
        defaultVant: 'bill-o'
    }
}

/**
 * /m/function 菜单图标候选链：sys_menu.icon -> apps-o
 */
export function getMenuAppIconSpec(menu) {
    return {
        icon: (menu && menu.icon) || '',
        fallbackIcon: '',
        defaultVant: 'apps-o'
    }
}
