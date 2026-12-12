import { marked } from 'marked'
import { sanitizeHtml } from './sanitizeHtml'

/**
 * 项目内唯一的 Markdown → 安全 HTML 入口：解析结果一律经过 DOMPurify 消毒。
 * 业务代码不得直接调用 marked.parse 后再自行渲染；新增 Markdown 渲染请统一使用本函数。
 * @param {string} content Markdown 源文本（通常来自 AI 输出或用户内容，按不可信数据处理）
 * @param {object} [options] marked 解析选项，默认开启 GFM 与换行即 <br>
 * @returns {string} 已消毒的 HTML
 */
export function renderSafeMarkdown(content, options = { gfm: true, breaks: true }) {
    if (!content) return ''
    return sanitizeHtml(String(marked.parse(String(content), options)))
}
