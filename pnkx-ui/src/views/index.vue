<template>
    <main ref="root" class="workbench-dashboard" @click.capture="rememberTrigger">
        <header class="wb-toolbar">
            <div class="wb-title">
                <h1>生活工作台</h1>
                <p><time :datetime="today">{{ todayLabel }}</time></p>
            </div>
            <div class="wb-actions">
                <template v-if="!centerActive">
                    <router-link v-for="(action, index) in actions" :key="action.id"
                        :to="withReturn(action.target)" :data-workbench-trigger="action.id"
                        class="wb-control" :class="{ 'wb-primary': index === 0 }">
                        <el-icon v-if="index === 0 && action.create" aria-hidden="true"><Plus /></el-icon>
                        {{ action.label }}
                    </router-link>
                </template>
                <button v-if="centerAllowed" type="button" class="wb-control wb-switch" @click="toggleView">
                    {{ centerActive ? '切换到传统工作台' : '切换到行动中心' }}
                </button>
            </div>
        </header>

        <action-center v-if="centerActive" :authorized-entries="centerEntries"
            @navigate="target => router.push(withReturn(target))" @forbidden="onCenterForbidden" />
        <template v-else>
            <div v-if="!visibleCards.length && !actions.length" class="wb-card wb-no-access">
                <p>暂无可访问模块，请联系管理员</p>
                <router-link :to="withReturn({ path: '/user/profile' })" data-workbench-trigger="profile" class="wb-control">个人设置</router-link>
            </div>

            <div v-else class="wb-grid" :class="{ 'wb-no-primary': !hasPrimaryCard, 'wb-no-secondary': !hasSecondaryCard }">
                <div v-if="hasPrimaryCard" class="wb-column">
                    <workbench-card v-if="showCard('pending')" card="pending" :title="admin ? '今日待处理' : '我的待办'"
                        :icon="List" :state="cards.pending" @retry="load('pending')">
                        <template #actions>
                            <select v-if="cards.pending.data?.length" v-model="pendingFilter" aria-label="待处理筛选" class="wb-control">
                                <option value="all">全部类型</option>
                                <option v-for="filter in pendingFilters" :key="filter.value" :value="filter.value">{{ filter.label }}</option>
                            </select>
                        </template>
                        <ul v-if="pendingRows.length" class="wb-rows">
                            <li v-for="item in pendingRows" :key="item.id" class="wb-row">
                                <div class="wb-row-copy">
                                    <strong>{{ item.title }}</strong>
                                    <span v-if="item.date" class="wb-meta">{{ formatDateTime(item.date) }}</span>
                                </div>
                                <span class="wb-tag" :class="{ 'wb-danger': item.priority === 0, 'wb-warning': item.priority === 1 }">{{ item.status }}</span>
                                <router-link :to="withReturn(item.target)" :data-workbench-trigger="item.id" class="wb-link">{{ item.kind === 'review' ? '去处理' : '查看' }}</router-link>
                                <button v-if="item.todoId && can('todo', 'edit')" type="button" class="wb-link"
                                    :disabled="!!completing" @click="completeTodo(item)">完成</button>
                            </li>
                        </ul>
                        <p v-else class="wb-empty">
                            {{ pendingFilter === 'all' ? (admin ? '目前没有待处理事项' : '你目前没有未完成的待办') : '该类型暂无待处理事项' }}
                            <button v-if="pendingFilter !== 'all'" type="button" class="wb-link" @click="pendingFilter = 'all'">清除筛选</button>
                        </p>
                        <div v-if="pendingDestination" class="wb-card-footer">
                            <router-link :to="withReturn(pendingDestination)" data-workbench-trigger="all-pending" class="wb-link">查看全部{{ pendingDestinationLabel }} <span aria-hidden="true">›</span></router-link>
                        </div>
                    </workbench-card>

                    <workbench-card v-if="showCard('bill')" card="bill" title="今日账单" :icon="Wallet" :state="cards.bill" @retry="load('bill')">
                        <dl class="wb-totals">
                            <div v-for="total in billTotals" :key="total.label">
                                <dt>{{ total.label }}</dt>
                                <dd :class="'wb-amount-' + total.tone">{{ total.text }}</dd>
                            </div>
                        </dl>
                        <ul v-if="billRows.length" class="wb-rows">
                            <li v-for="row in billRows" :key="row.id" class="wb-row">
                                <div class="wb-row-copy">
                                    <router-link :to="withReturn(recordTarget(menus.bill, { recordId: row.id }))"
                                        :data-workbench-trigger="'bill-' + row.id" class="wb-link wb-bill-title">{{ row.title }}</router-link>
                                    <span class="wb-meta">{{ row.description }}</span>
                                </div>
                                <span class="wb-money" :class="'wb-amount-' + row.tone">{{ row.text }}</span>
                            </li>
                        </ul>
                        <p v-else class="wb-empty">今天还没有账单记录</p>
                        <div class="wb-card-footer">
                            <router-link :to="withReturn(menus.bill)" data-workbench-trigger="all-bills" class="wb-link">查看全部账单 <span aria-hidden="true">›</span></router-link>
                        </div>
                    </workbench-card>
                </div>

                <div v-if="hasSecondaryCard" class="wb-column">
                    <workbench-card v-if="showCard('calendar')" card="calendar" title="今日日程" :icon="Calendar"
                        :state="cards.calendar" @retry="load('calendar')">
                        <div class="wb-calendar" aria-hidden="true">
                            <strong>{{ monthLabel }}</strong>
                            <div class="wb-calendar-grid">
                                <span v-for="day in ['一', '二', '三', '四', '五', '六', '日']" :key="day">{{ day }}</span>
                                <span v-for="day in monthOffset" :key="'blank' + day"></span>
                                <span v-for="day in monthLength" :key="day" :class="{ 'wb-today': day === todayNumber, 'wb-event-day': eventDays.has(day) }">{{ day }}</span>
                            </div>
                        </div>
                        <ul v-if="todayEvents.length" class="wb-rows">
                            <li v-for="event in todayEvents" :key="event.key" class="wb-row">
                                <div class="wb-row-copy"><strong>{{ event.title }}</strong></div>
                                <router-link v-if="event.target" :to="withReturn(event.target)" :data-workbench-trigger="event.key" class="wb-link">查看</router-link>
                            </li>
                        </ul>
                        <p v-else class="wb-empty">今天暂无日程</p>
                        <div class="wb-card-footer">
                            <router-link :to="withReturn(menus.calendar)" data-workbench-trigger="full-calendar" class="wb-link">查看日历 <span aria-hidden="true">›</span></router-link>
                        </div>
                    </workbench-card>

                    <workbench-card v-if="showCard('reminder')" card="reminder" :title="admin ? '提醒' : '我的提醒'" :icon="Bell"
                        :state="cards.reminder" @retry="load('reminder')">
                        <p v-if="!cards.reminder.data.length" class="wb-empty">你目前没有未读提醒</p>
                        <template v-else>
                            <p class="wb-meta wb-summary">未读 {{ cards.reminder.data.length }} 条</p>
                            <ul class="wb-rows">
                                <li v-for="item in cards.reminder.data.slice(0, 3)" :key="item.id" class="wb-row">
                                    <div class="wb-row-copy"><strong>{{ item.title || '生活提醒' }}</strong></div>
                                    <span v-if="item.sendTime" class="wb-meta">{{ formatDateTime(item.sendTime) }}</span>
                                </li>
                            </ul>
                        </template>
                        <div class="wb-card-footer">
                            <router-link :to="withReturn(menus.reminder)" data-workbench-trigger="all-reminders" class="wb-link">查看提醒 <span aria-hidden="true">›</span></router-link>
                        </div>
                    </workbench-card>

                    <workbench-card v-if="showCard('shopping')" card="shopping" title="购物清单" :icon="ShoppingCart"
                        :state="cards.shopping" @retry="load('shopping')">
                        <template #actions>
                            <select v-if="cards.shopping.data?.lists.length" v-model="shoppingFilter" aria-label="筛选购物清单" class="wb-control">
                                <option value="">全部清单</option>
                                <option v-for="list in cards.shopping.data.lists" :key="list.id" :value="String(list.id)">{{ list.name }}</option>
                            </select>
                        </template>
                        <p v-if="!shoppingItems.length" class="wb-empty">
                            {{ shoppingFilter ? '这份清单暂无待购物品' : '暂无待购物品' }}
                            <button v-if="shoppingFilter" type="button" class="wb-link" @click="shoppingFilter = ''">清除筛选</button>
                        </p>
                        <template v-else>
                            <p class="wb-meta wb-summary">待购 {{ shoppingItems.length }} 项</p>
                            <ul class="wb-rows">
                                <li v-for="item in shoppingItems.slice(0, 3)" :key="item.id" class="wb-row">
                                    <div class="wb-row-copy"><strong>{{ item.name }}</strong></div>
                                    <span class="wb-meta">× {{ item.quantity }}</span>
                                </li>
                            </ul>
                        </template>
                        <div class="wb-card-footer">
                            <router-link :to="withReturn(recordTarget(menus.shopping, shoppingFilter ? { listId: shoppingFilter } : {}))"
                                data-workbench-trigger="all-shopping" class="wb-link">打开清单 <span aria-hidden="true">›</span></router-link>
                        </div>
                    </workbench-card>
                </div>
            </div>
        </template>
    </main>
</template>

<script setup>
import { computed, nextTick, onActivated, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useStore } from 'vuex'
import { Bell, Calendar, List, Plus, ShoppingCart, Wallet } from '@element-plus/icons-vue'
import dayjs from 'dayjs'
import { ElMessage } from 'element-plus'
import ActionCenter from '@/components/ActionCenter.vue'
import { updateDo } from '@/api/px/life/todo'
import { getBookkeepingAmount, getBookkeepingTypeDifference } from '@/utils/bookkeepingAmount'
import { getFeatureCapabilities } from '@/utils/featureCapabilities'
import { getToken } from '@/utils/auth'
import { registerAccessRoutes } from '@/permission'
import { isForbidden } from '@/utils/request'
import WorkbenchCard from './homepage/workbench/Card.vue'
import { loadBills, loadCalendar, loadPending, loadReminders, loadShopping } from './homepage/workbench/data'
import { getWorkbenchMenus, hasWorkbenchPermission, recordTarget, takeWorkbenchChange } from './homepage/workbench/routes'

defineOptions({ name: 'Index' })

const store = useStore()
const router = useRouter()
const route = useRoute()
const root = ref(null)
const date = ref(dayjs())
const today = computed(() => date.value.format('YYYY-MM-DD'))
const todayLabel = computed(() => new Intl.DateTimeFormat('zh-CN', { month: 'long', day: 'numeric', weekday: 'long' }).format(date.value.toDate()))
const monthLabel = computed(() => date.value.format('YYYY 年 M 月'))
const monthLength = computed(() => date.value.daysInMonth())
const monthOffset = computed(() => (date.value.startOf('month').day() + 6) % 7)
const todayNumber = computed(() => date.value.date())
const formatDateTime = value => dayjs(value).isValid() ? dayjs(value).format('MM-DD HH:mm') : value

const account = computed(() => String(store.getters.id))
const token = computed(() => store.getters.token)
const admin = computed(() => store.getters.roles.some(role => role === 'admin' || role === 'super'))
const can = (module, operation) => hasWorkbenchPermission(store.getters.permissions, `px:life:${module}:${operation}`)
const menuRevision = ref(0)
const menus = computed(() => {
    // Vue Router's matcher is updated after the permission store commits its new menus.
    void menuRevision.value
    return getWorkbenchMenus(router)
})

const centerEntries = computed(() => ({
    todo: menus.value.todo,
    meal: recordTarget(menus.value.lifeManager, { tab: 'meal' }),
    shopping: menus.value.shopping,
    bookkeeping: menus.value.bill,
    diary: menus.value.diary,
    report: recordTarget(menus.value.lifeManager, { tab: 'report' })
}))
const capabilities = ref(false)
const centerDenied = ref(false)
const centerAllowed = computed(() => capabilities.value && !centerDenied.value && Object.values(centerEntries.value).some(Boolean))
const viewMode = ref(readViewMode())
const centerActive = computed(() => centerAllowed.value && viewMode.value === 'center')
function readViewMode() {
    try {
        return localStorage.getItem('pnkx-home-view') === 'center' ? 'center' : 'classic'
    } catch {
        return 'classic'
    }
}
function toggleView() {
    if (!centerAllowed.value) return
    viewMode.value = centerActive.value ? 'classic' : 'center'
    if (history.state?.workbench?.entry === entry) {
        history.replaceState({
            ...history.state, workbench: { ...history.state.workbench, viewMode: viewMode.value }
        }, '')
    }
    try {
        localStorage.setItem('pnkx-home-view', viewMode.value)
    } catch { /* The explicit choice still applies to this visit. */ }
}
let capabilityRequest = 0
async function refreshCapabilities() {
    const request = ++capabilityRequest
    const allowed = await getFeatureCapabilities().then(data => data.actionCenterV2 === true, () => false)
    if (request === capabilityRequest) capabilities.value = allowed
}

const loaders = {
    pending: () => loadPending({ menus: menus.value, admin: admin.value, account: account.value, today: today.value }),
    bill: loadBills,
    calendar: () => loadCalendar(today.value),
    reminder: loadReminders,
    shopping: loadShopping
}
const emptyCard = () => ({ data: null, loading: false, error: false, denied: false, updated: '', request: 0 })
const cards = reactive(Object.fromEntries(Object.keys(loaders).map(key => [key, emptyCard()])))
const allowedCards = computed(() => {
    const { todo, bill, calendar, reminder, shopping, message, friendlink, notice, noticeDetail } = menus.value
    return {
        pending: !!(todo || (admin.value && (message || friendlink || (notice && noticeDetail)))),
        bill: admin.value && !!bill,
        calendar: !!calendar,
        reminder: !!reminder,
        shopping: admin.value && !!shopping
    }
})
const showCard = key => allowedCards.value[key] || cards[key].denied
const visibleCards = computed(() => Object.keys(cards).filter(showCard))
const hasPrimaryCard = computed(() => showCard('pending') || showCard('bill'))
const hasSecondaryCard = computed(() => ['calendar', 'reminder', 'shopping'].some(showCard))

const actions = computed(() => {
    const { article, articleEdit, todo, bill, diary, calendar, reminder, shopping } = menus.value
    const canAddArticle = article && articleEdit && hasWorkbenchPermission(store.getters.permissions, 'px:article:add')
    const creates = {
        article: canAddArticle && { id: 'article-add', label: '新建文章', target: articleEdit },
        bill: bill && can('bookkeeping', 'add') && { id: 'bill-add', label: '记一笔', target: recordTarget(bill, { remember: 1 }) },
        todo: todo && can('todo', 'add') && { id: 'todo-add', label: '新建待办', target: recordTarget(todo, { create: 1 }) },
        diary: diary && can('diary', 'add') && { id: 'diary-add', label: '写日记', target: recordTarget(diary, { create: 1 }) }
    }
    if (cards.bill.denied) creates.bill = false
    if (cards.pending.denied) creates.todo = false
    const order = admin.value ? ['article', 'bill', 'todo', 'diary'] : ['todo', 'bill', 'diary']
    const createActions = order.map(key => creates[key]).filter(Boolean).map(action => ({ ...action, create: true }))
    const views = [
        { id: 'todo-list', label: '查看待办', target: !cards.pending.denied && todo },
        { id: 'calendar-list', label: '查看日历', target: !cards.calendar.denied && calendar },
        { id: 'reminder-list', label: '查看提醒', target: !cards.reminder.denied && reminder },
        { id: 'bill-list', label: '查看账单', target: !cards.bill.denied && bill },
        { id: 'diary-list', label: '查看日记', target: diary },
        { id: 'shopping-list', label: '查看购物清单', target: !cards.shopping.denied && shopping },
        { id: 'article-list', label: '查看文章', target: article }
    ].filter(action => action.target)
    if (!createActions.length) return views.slice(0, 1)
    const extra = admin.value ? views.filter(action => ['calendar-list', 'reminder-list', 'diary-list'].includes(action.id)) : []
    return [...createActions, ...extra.filter(action => !creates.diary || action.id !== 'diary-list')]
})

const pendingFilter = ref('all')
const pendingFilters = computed(() => [
    { value: 'todo', label: '待办事项', allowed: menus.value.todo },
    { value: 'review', label: '审核事项', allowed: admin.value && (menus.value.message || menus.value.friendlink) },
    { value: 'notice', label: '未读通知', allowed: admin.value && menus.value.notice && menus.value.noticeDetail }
].filter(filter => filter.allowed))
const pendingRows = computed(() => (cards.pending.data || []).filter(item => pendingFilters.value.some(filter => filter.value === item.kind) &&
    router.resolve(item.target).matched.some(record => record.meta.viewPath) &&
    (pendingFilter.value === 'all' || item.kind === pendingFilter.value)).slice(0, 4))
const pendingModule = computed(() => {
    const { todo, message, friendlink, notice } = menus.value
    if (pendingFilter.value === 'notice') return 'notice'
    if (pendingFilter.value === 'review') return message ? 'message' : 'friendlink'
    if (todo) return 'todo'
    return admin.value && (message ? 'message' : friendlink ? 'friendlink' : notice ? 'notice' : null)
})
const pendingDestination = computed(() => menus.value[pendingModule.value])
const pendingDestinationLabel = computed(() => ({ todo: '待办', message: '留言', friendlink: '友链', notice: '通知' })[pendingModule.value])

const billTotals = computed(() => ['收入', '支出'].map((label, index) => ({
    label, ...getBookkeepingAmount(cards.bill.data?.totals[index], String(index))
})))
const billRows = computed(() => (cards.bill.data?.rows || []).map(row => {
    const type = getBookkeepingTypeDifference(row)
    const label = ({ 0: '收入', 1: '支出', 2: '转账', 3: '调整' })[type]
    const from = row.accountObject?.accountName
    const to = row.otherAccountObject?.accountName
    return {
        id: row.id,
        title: row.typeObject?.typeName || label || '账单',
        description: [label, type === '2' ? `${from || '转出'} → ${to || '转入'}` : from, formatDateTime(row.payTime)].filter(Boolean).join(' · '),
        ...getBookkeepingAmount(row.money, type)
    }
}))
const calendarEvents = computed(() => (cards.calendar.data || []).filter(event => {
    const module = ({
        todo: 'todo', bookkeeping: 'bill', commemoration: 'commemoration', menstruation: 'menstruation',
        meal_plan: 'lifeManager', shopping_plan: 'shopping', reading_goal: 'book', life_report: 'lifeManager'
    })[event.sourceType]
    return !module || (menus.value[module] && !cards[module]?.denied)
}))
const eventDays = computed(() => new Set(calendarEvents.value.map(event => dayjs(event.date).date())))
const todayEvents = computed(() => calendarEvents.value.filter(event => event.date?.slice(0, 10) === today.value)
    .slice(0, 3).map((event, index) => ({
        title: event.title,
        key: `event-${event.sourceType}-${event.sourceId}-${index}`,
        target: event.sourceType === 'todo' ? recordTarget(menus.value.todo, { id: event.sourceId }) :
            event.sourceType === 'bookkeeping' ? recordTarget(menus.value.bill, { recordId: event.sourceId }) :
                event.sourceType === 'life_report' ? recordTarget(menus.value.lifeManager, { tab: 'report', historyId: event.sourceId }) : null
    })))
const shoppingFilter = ref('')
const shoppingItems = computed(() => (cards.shopping.data?.items || []).filter(item => !shoppingFilter.value || String(item.listId) === shoppingFilter.value))

let permissionRefresh
function refreshPermissions() {
    if (!permissionRefresh) {
        const requestedToken = getToken()
        permissionRefresh = store.dispatch('GetInfo').then(async ({ roles }) => {
            const routes = await store.dispatch('GenerateRoutes', { roles })
            if (requestedToken !== getToken()) return
            registerAccessRoutes(routes)
            menuRevision.value++
        }).catch(() => { /* The denied card remains closed if the refresh fails. */ })
            .finally(() => { permissionRefresh = null })
    }
    return permissionRefresh
}
function onCenterForbidden() {
    centerDenied.value = true
    refreshPermissions()
}
async function load(key) {
    const card = cards[key]
    if (card.loading || card.denied || !allowedCards.value[key] || centerActive.value) return
    const request = ++card.request
    const requestToken = getToken()
    card.loading = true
    try {
        const data = await loaders[key]()
        if (request !== card.request || requestToken !== getToken() || !allowedCards.value[key]) return
        card.data = data
        card.updated = new Intl.DateTimeFormat('zh-CN', { month: 'numeric', day: 'numeric', hour: '2-digit', minute: '2-digit', second: '2-digit' }).format(new Date())
        card.error = false
    } catch (error) {
        if (request !== card.request || requestToken !== getToken()) return
        card.error = !isForbidden(error)
        if (isForbidden(error)) {
            card.denied = true
            card.data = null
            await refreshPermissions()
        }
    } finally {
        if (request === card.request) {
            card.loading = false
            restorePosition()
        }
    }
}

const completing = ref(null)
async function completeTodo(item) {
    if (completing.value || !can('todo', 'edit')) return
    const requestedToken = getToken()
    completing.value = item.todoId
    try {
        await updateDo({ id: item.todoId, status: true, finishBy: account.value, finishTime: dayjs().format('YYYY-MM-DD HH:mm:ss') })
        if (getToken() !== requestedToken) return
        ElMessage.success('待办已完成')
        await load('pending')
        document.getElementById('workbench-pending')?.focus({ preventScroll: true })
    } catch (error) {
        if (getToken() === requestedToken && isForbidden(error)) {
            cards.pending.request++
            cards.pending.loading = false
            cards.pending.denied = true
            cards.pending.data = null
            await refreshPermissions()
        }
    } finally {
        if (getToken() === requestedToken) completing.value = null
    }
}

function refreshAvailable() {
    for (const key of Object.keys(cards)) {
        if (!allowedCards.value[key]) {
            const { request, denied } = cards[key]
            Object.assign(cards[key], emptyCard(), { request: request + 1, denied })
        } else if (cards[key].data === null && !cards[key].error) {
            load(key)
        }
    }
}

const createEntry = () => `${performance.timeOrigin}-${performance.now()}`
let entry = createEntry()
let restore
function withReturn(target) {
    return { ...target, state: { workbenchFrom: account.value, workbenchEntry: entry } }
}
function rememberTrigger(event) {
    if (event.button || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return
    const trigger = event.target.closest('[data-workbench-trigger]')
    if (!trigger) return
    history.replaceState({
        ...history.state,
        workbench: {
            entry, account: account.value, viewMode: viewMode.value, pendingFilter: pendingFilter.value,
            shoppingFilter: shoppingFilter.value, scroll: root.value.closest('.app-main').scrollTop,
            trigger: trigger.dataset.workbenchTrigger, card: trigger.closest('[data-card]')?.dataset.card
        }
    }, '')
}
function restorePosition() {
    nextTick(() => {
        if (!restore || !root.value || route.path !== '/index') return
        if (restore.card && cards[restore.card].loading) return
        const trigger = Array.from(root.value.querySelectorAll('[data-workbench-trigger]'))
            .find(element => element.dataset.workbenchTrigger === restore.trigger)
        const scroller = root.value.closest('.app-main')
        scroller.scrollTop = restore.scroll
        const focus = trigger || document.getElementById(`workbench-${restore.card}`) || root.value.querySelector('h1')
        if (focus?.tagName === 'H1') focus.tabIndex = -1
        focus?.focus({ preventScroll: true })
        restore = null
    })
}
function enter() {
    if (route.path !== '/index') return
    const lastDate = today.value
    date.value = dayjs()
    if (lastDate !== today.value) {
        for (const key of ['pending', 'bill', 'calendar']) cards[key].data = null
    }
    const saved = history.state?.workbench
    if (saved?.account === account.value) {
        entry = saved.entry
        restore = saved
        viewMode.value = saved.viewMode
        pendingFilter.value = saved.pendingFilter
        shoppingFilter.value = saved.shoppingFilter
        const changed = takeWorkbenchChange(entry)
        if (changed) load(changed)
    }
    refreshAvailable()
    restorePosition()
}
watch([allowedCards, centerActive], refreshAvailable)
watch([token, account], () => {
    capabilityRequest++
    capabilities.value = false
    centerDenied.value = false
    restore = null
    entry = createEntry()
    viewMode.value = readViewMode()
    pendingFilter.value = 'all'
    shoppingFilter.value = ''
    completing.value = null
    for (const card of Object.values(cards)) Object.assign(card, emptyCard(), { request: card.request + 1 })
    if (getToken()) {
        refreshAvailable()
        refreshCapabilities()
    }
})
let capabilityTimer
onMounted(() => {
    refreshCapabilities()
    capabilityTimer = setInterval(() => {
        if (route.path === '/index') refreshCapabilities()
    }, 30000)
})
onActivated(() => enter())
onBeforeUnmount(() => {
    capabilityRequest++
    clearInterval(capabilityTimer)
    for (const card of Object.values(cards)) card.request++
})
</script>

<style src="./homepage/workbench/workbench.scss" lang="scss"></style>
