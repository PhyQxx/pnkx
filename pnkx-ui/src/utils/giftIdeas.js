/**
 * 礼物想法的纯函数：状态流转、按纪念日分组、日期倒计时、纪念日筹备的日期推算。
 * 状态与后端 px_gift_idea.status 一致，单向流转：idea → decided → purchased → given。
 */

export const GIFT_STATUS_ORDER = ['idea', 'decided', 'purchased', 'given']

export const GIFT_STATUS_LABELS = {
    idea: '想法',
    decided: '已定',
    purchased: '已购买',
    given: '已送出'
}

/** 还没送出的想法 */
export function isGiftOpen(status) {
    return !!status && status !== 'given'
}

/** 推进一步后的状态；已送出返回 null */
export function nextGiftStatus(status) {
    const index = GIFT_STATUS_ORDER.indexOf(status)
    return index >= 0 && index < GIFT_STATUS_ORDER.length - 1 ? GIFT_STATUS_ORDER[index + 1] : null
}

export function giftStatusLabel(status) {
    return GIFT_STATUS_LABELS[status] || status || ''
}

// ---- 金额 ----

// 展示用金额：2 → "2"，300.5 → "300.5"
export function plainAmount(value) {
    const number = Number(value)
    if (!Number.isFinite(number)) return ''
    return String(parseFloat(number.toFixed(2)))
}

// 进行中想法的预算合计（元）；没有一条填了预算返回 null
export function giftBudgetTotal(list) {
    const amounts = list.filter(isOpenIdea).map(idea => idea.budgetAmount).filter(amount => amount !== null && amount !== undefined && amount !== '')
    return amounts.length ? amounts.reduce((sum, amount) => sum + Number(amount), 0) : null
}

function isOpenIdea(idea) {
    return isGiftOpen(idea.status)
}

// ---- 日期 ----

function startOfDay(date) {
    return new Date(date.getFullYear(), date.getMonth(), date.getDate())
}

// 解析 yyyy-MM-dd（按本地时区，避免 new Date('2026-12-20') 按 UTC 解析在东八区差一天）
function parseDay(text) {
    const match = /^(\d{4})-(\d{1,2})-(\d{1,2})/.exec(String(text || ''))
    return match ? new Date(Number(match[1]), Number(match[2]) - 1, Number(match[3])) : null
}

function formatDay(date) {
    const month = String(date.getMonth() + 1).padStart(2, '0')
    const day = String(date.getDate()).padStart(2, '0')
    return date.getFullYear() + '-' + month + '-' + day
}

/** 距离某天还有几天：今天 0，过去为负；无效日期返回 null */
export function daysUntil(dateText, today = new Date()) {
    const target = parseDay(dateText)
    return target ? Math.round((target - startOfDay(today)) / 86400000) : null
}

/** “还有 16 天”“今天”“已过去 3 天”；无效或没填日期返回空串 */
export function giftCountdown(dateText, today = new Date()) {
    const days = daysUntil(dateText, today)
    if (days === null) return ''
    if (days === 0) return '今天'
    return days < 0 ? '已过去 ' + (-days) + ' 天' : '还有 ' + days + ' 天'
}

// 2 月 29 日在平年落到 3 月 1 日，按纪念日排期的惯例改到 2 月最后一天
function safeDate(year, monthIndex, day) {
    const date = new Date(year, monthIndex, day)
    return date.getMonth() === monthIndex ? date : new Date(year, monthIndex + 1, 0)
}

/**
 * 纪念日的下一次出现日期（yyyy-MM-dd）：每年重复的取下一次周年（今天也算），
 * 一次性的取原日期；一次性且已过、或没有日期时返回 null。
 */
export function nextOccurrence(day, today = new Date()) {
    const original = parseDay(day && day.date)
    if (!original) return null
    const month = original.getMonth()
    const dayOfMonth = original.getDate()
    let candidate = safeDate(today.getFullYear(), month, dayOfMonth)
    if (candidate < startOfDay(today)) {
        if (!day.repeat) return null
        candidate = safeDate(today.getFullYear() + 1, month, dayOfMonth)
    }
    return formatDay(candidate)
}

/** 纪念日筹备建议的完成日期：纪念日提前 7 天，不早于今天 */
export function suggestedDueDate(occurrenceDate, today = new Date()) {
    const occurrence = parseDay(occurrenceDate)
    if (!occurrence) return formatDay(startOfDay(today))
    const due = new Date(occurrence.getFullYear(), occurrence.getMonth(), occurrence.getDate() - 7)
    return formatDay(due < startOfDay(today) ? startOfDay(today) : due)
}

// ---- 分组 ----

/**
 * 按纪念日分组（未关联的归到一组）：组内按赠送日期、编号排，组间按最早的赠送日期排，未关联的放最后。
 * 用于页面展示；分组只针对传入的数据（通常是当前页）。
 */
export function groupGiftIdeas(list) {
    const map = new Map()
    list.forEach(idea => {
        const key = idea.commemorationId ? 'd' + idea.commemorationId : 'none'
        if (!map.has(key)) {
            map.set(key, { key, title: idea.commemorationName || '未关联纪念日', linked: !!idea.commemorationId, ideas: [] })
        }
        map.get(key).ideas.push(idea)
    })
    const groups = Array.from(map.values())
    groups.forEach(group => {
        group.ideas.sort((a, b) => String(a.occurrenceDate).localeCompare(String(b.occurrenceDate)) || (a.id || 0) - (b.id || 0))
        group.date = group.linked ? group.ideas[0].occurrenceDate : null
        const amounts = group.ideas.map(idea => idea.budgetAmount).filter(amount => amount !== null && amount !== undefined && amount !== '')
        group.budget = amounts.length ? amounts.reduce((sum, amount) => sum + Number(amount), 0) : null
    })
    return groups.sort((a, b) => {
        if (a.date === null) return 1
        if (b.date === null) return -1
        return String(a.date).localeCompare(String(b.date))
    })
}
