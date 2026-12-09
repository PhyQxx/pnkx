import dayjs from 'dayjs'
import { listDo } from '@/api/px/life/todo'
import { listRecord } from '@/api/px/life/bookkeeping/record'
import { getMonthEvents } from '@/api/px/life/calendar'
import { listNotifications } from '@/api/px/life/reminder'
import { listShoppingItem, listShoppingList } from '@/api/px/life/shopping'
import { getMessageExamine } from '@/api/px/blog/message'
import { listLink } from '@/api/px/blog/link'
import { getUnreadNoticeList } from '@/api/system/notice'
import { groupItems } from '@/utils/shoppingGroups'
import { getBookkeepingTypeDifference } from '@/utils/bookkeepingAmount'
import { recordTarget } from './routes'

async function allPages(api, params) {
    const rows = []
    const pageSize = 100
    for (let pageNum = 1; ; pageNum++) {
        const response = await api({ ...params, pageNum, pageSize })
        const page = response.rows || response.data || []
        rows.push(...page)
        if (!page.length || (response.total == null ? page.length < pageSize : rows.length >= response.total)) return rows
    }
}

export async function loadPending({ menus, admin, account, today }) {
    const requests = []
    if (menus.todo) {
        requests.push(allPages(listDo, { status: '0', createBy: account }).then(rows => rows
            .filter(todo => ![true, 1, '1'].includes(todo.status))
            .map(todo => {
                const due = todo.planEndTime?.slice(0, 10)
                const priority = due && due < today ? 0 : due === today ? 1 : 2
                return {
                    id: `todo-${todo.id}`, todoId: todo.id, title: todo.content, kind: 'todo', date: todo.planEndTime,
                    priority, created: todo.createTime, status: ['已逾期', '今日到期', '待办'][priority],
                    target: recordTarget(menus.todo, { id: todo.id })
                }
            })))
    }
    if (admin && menus.message) {
        requests.push(getMessageExamine({ state: '0', pageNum: 1, pageSize: 4 }).then(({ rows = [] }) => rows.map(row => ({
            id: `message-${row.id}`, title: `待查阅留言 · ${row.nickName || row.articleTitle || '留言'}`,
            status: '待查阅', kind: 'review', source: 'message', priority: 2, date: row.createTime,
            target: menus.message
        }))))
    }
    if (admin && menus.friendlink) {
        requests.push(listLink({ status: '0', pageNum: 1, pageSize: 4 }).then(({ rows = [] }) => rows.map(row => ({
            id: `friendlink-${row.id}`, title: row.title, status: '待审核', kind: 'review', source: 'friendlink', priority: 2,
            date: row.createTime, target: menus.friendlink
        }))))
    }
    if (admin && menus.notice && menus.noticeDetail) {
        requests.push(getUnreadNoticeList().then(response => (Array.isArray(response) ? response : response.data || []).map(row => ({
            id: `notice-${row.noticeId}`, title: row.noticeTitle, status: '未读通知', kind: 'notice',
            priority: 2, date: row.createTime, target: recordTarget(menus.noticeDetail, { noticeId: row.noticeId })
        }))))
    }
    const rows = (await Promise.all(requests)).flat()
    return rows.sort((a, b) => a.priority - b.priority ||
        (a.priority < 2 ? String(a.date).localeCompare(String(b.date)) :
            String(b.created || b.date || '').localeCompare(String(a.created || a.date || ''))))
}

export async function loadBills() {
    const rows = await allPages(listRecord, { version: 1 })
    rows.sort((a, b) => (b.payTime || '').localeCompare(a.payTime || ''))
    return {
        rows: rows.slice(0, 3),
        totals: ['0', '1'].map(type => {
            const entries = rows.filter(row => getBookkeepingTypeDifference(row) === type)
            if (entries.some(({ money }) => money == null || String(money).trim() === '' || !Number.isFinite(Number(money)))) return null
            return entries.reduce((total, { money }) => total + Math.round(Math.abs(Number(money)) * 100), 0) / 100
        })
    }
}

export async function loadCalendar(today) {
    const current = dayjs(today)
    const offset = (current.day() + 6) % 7
    const weekStart = current.subtract(offset, 'day')
    const weekEnd = weekStart.add(6, 'day')
    const monthStart = current.startOf('month')
    const monthEnd = current.endOf('month')
    const start = weekStart.isBefore(monthStart) ? weekStart : monthStart
    const end = weekEnd.isAfter(monthEnd) ? weekEnd : monthEnd
    const { data } = await getMonthEvents(start.format('YYYY-MM-DD'), end.format('YYYY-MM-DD'))
    return data || []
}

export async function loadReminders() {
    const { data } = await listNotifications()
    return (data || []).filter(row => String(row.status) === '0')
}

export async function loadShopping() {
    const lists = await allPages(listShoppingList)
    const items = (await Promise.all(lists.map(list => allPages(listShoppingItem, { listId: list.id })))).flat()
    return { lists, items: groupItems(items).needed }
}
