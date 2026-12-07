const menuComponents = {
    article: 'px/blog/article',
    articleEdit: 'px/blog/article/edit',
    todo: 'px/life/todo',
    diary: 'px/life/diary',
    bill: 'px/life/bookkeeping/record',
    calendar: 'px/life/calendar',
    reminder: 'px/life/reminder',
    shopping: 'px/life/shopping',
    lifeManager: 'px/life/lifeManager',
    message: 'px/blog/message',
    friendlink: 'px/blog/friendlink',
    notice: 'system/notice',
    noticeDetail: 'system/notice/details',
    card: 'px/life/card',
    commemoration: 'px/life/commemorationDay',
    menstruation: 'px/life/menstruationAssistant',
    book: 'px/app/book'
}

export function getWorkbenchMenus(router) {
    const routes = router.getRoutes()
    const menus = Object.fromEntries(Object.entries(menuComponents).map(([key, component]) => {
        const route = routes.find(route => route.meta.viewPath?.replace(/\/index$/, '') === component)
        return [key, route ? { path: route.path } : null]
    }))
    // 生活管家合并了完整日历与购物清单。
    if (menus.lifeManager) {
        menus.calendar ||= { ...menus.lifeManager, query: { tab: 'calendar' } }
        menus.shopping ||= { ...menus.lifeManager, query: { tab: 'shopping' } }
    }
    return menus
}

export function hasWorkbenchPermission(permissions, permission) {
    return permissions.includes('*:*:*') || permissions.includes(permission)
}

export function recordTarget(target, query) {
    return target && { ...target, query: { ...target.query, ...query } }
}

export function isWorkbenchReturn(account) {
    const state = window.history.state
    return state?.workbenchFrom === String(account) && state.back === '/index'
}

const workbenchChanges = new Map()

export function markWorkbenchChanged(card) {
    const entry = window.history.state?.workbenchEntry
    if (entry) workbenchChanges.set(entry, card)
}

export function takeWorkbenchChange(entry) {
    const card = workbenchChanges.get(entry)
    workbenchChanges.delete(entry)
    return card
}
