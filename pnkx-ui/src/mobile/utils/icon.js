/**
 * 移动端统一图标解析器（浏览器/Vite 运行时入口）
 * 集成：移动端业务 SVG（icons.js）+ PC SVG sprite（virtual:svg-icons-names）+ 已安装 Vant 图标集 + 安全图片 URL
 */
import svgSpriteIds from 'virtual:svg-icons-names'
import { iconUrl } from '@/mobile/utils/icons'
import { VANT_ICON_NAMES } from '@/mobile/utils/vantIcons'
import {
    createIconResolver,
    getCategoryIconSpec,
    getMenuAppIconSpec,
    getRecordCardIconSpec,
    isRecentCategoryGroup,
    normalizeIconInput,
    resolveSafeImageUrl
} from '@/mobile/utils/iconResolver'

const spriteNames = new Set(
    (Array.isArray(svgSpriteIds) ? svgSpriteIds : [])
        .map(id => String(id).replace(/^icon-/, ''))
        .filter(Boolean)
)

const isLocalHttpRuntime = typeof window !== 'undefined' && window.location && window.location.protocol === 'http:'

const resolver = createIconResolver({
    mobileIconUrl: iconUrl,
    spriteNames,
    vantIconNames: VANT_ICON_NAMES,
    apiBase: import.meta.env.VUE_APP_BASE_API || '',
    allowHttp: Boolean(import.meta.env.DEV) || isLocalHttpRuntime
})

export const registeredSpriteNames = spriteNames
export const resolveSingleIcon = resolver.resolveSingle
export const resolveIconChain = resolver.resolveChain
export const resolveMobileIcon = resolver.resolve

export {
    getCategoryIconSpec,
    getMenuAppIconSpec,
    getRecordCardIconSpec,
    isRecentCategoryGroup,
    normalizeIconInput,
    resolveSafeImageUrl
}
