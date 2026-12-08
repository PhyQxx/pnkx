<template>
    <main ref="root" class="workbench-dashboard" aria-label="生活工作台" tabindex="-1"
        :class="{ 'wb-is-single': singleSectionMode, 'wb-is-center': centerActive }" @click.capture="rememberTrigger">
        <header v-if="centerAllowed || primaryAction" ref="toolbarEl" class="wb-toolbar">
            <div class="wb-actions">
                <template v-if="!centerActive">
                    <router-link v-if="primaryAction"
                        :to="withReturn(primaryAction.target)" :data-workbench-trigger="primaryAction.id"
                        class="wb-control wb-primary">
                        <el-icon v-if="primaryAction.create" aria-hidden="true"><Plus /></el-icon>
                        {{ primaryAction.label }}
                    </router-link>
                    <router-link v-if="secondaryAction"
                        :to="withReturn(secondaryAction.target)" :data-workbench-trigger="secondaryAction.id"
                        class="wb-control">
                        {{ secondaryAction.label }}
                    </router-link>
                    <div v-if="moreActions.length || centerAllowed" ref="moreWrapRef" class="wb-menu-wrap">
                        <button ref="moreTriggerRef" type="button" class="wb-control wb-more-trigger"
                            aria-haspopup="menu" :aria-expanded="moreMenuOpen" @click="toggleMoreMenu">
                            更多 <span aria-hidden="true">▾</span>
                        </button>
                        <div v-if="moreMenuOpen" ref="moreMenuRef" class="wb-menu wb-menu--right" role="menu"
                            aria-label="更多操作" @keydown="onMenuKeydown($event, 'more')">
                            <router-link v-for="action in moreActions" :key="action.id"
                                role="menuitem" :to="withReturn(action.target)" :data-workbench-trigger="action.id"
                                class="wb-menu-item" @click="closeMenus(false)">
                                {{ action.label }}
                            </router-link>
                            <div v-if="moreActions.length && centerAllowed" class="wb-menu-divider" role="separator"></div>
                            <button v-if="centerAllowed" role="menuitem" type="button"
                                class="wb-menu-item wb-menu-item--accent" @click="switchToCenter">
                                切换到行动中心
                            </button>
                        </div>
                    </div>
                </template>
                <button v-else type="button" class="wb-control wb-switch" @click="toggleView">
                    返回生活工作台
                </button>
            </div>
        </header>

        <div v-if="centerActive" class="wb-center-stage">
            <action-center
                ref="actionCenterRef"
                :authorized-entries="centerEntries"
                :initial-state="centerRestoreState"
                @navigate="target => router.push(withReturn(target))"
                @forbidden="onCenterForbidden"
                @ready="restorePosition"
            />
        </div>
        <template v-else>
            <div v-if="!visibleCards.length && !actions.length" class="wb-card wb-no-access">
                <p>暂无可访问模块，请联系管理员</p>
                <router-link :to="withReturn({ path: '/user/profile' })" data-workbench-trigger="profile" class="wb-control">个人设置</router-link>
            </div>

            <template v-else>
                <nav v-if="singleSectionMode" class="wb-section-bar" aria-label="工作台分区">
                    <div v-if="!showSectionSelect" class="wb-section-tabs" role="tablist" aria-label="工作台分区">
                        <button
                            v-for="tab in sectionTabs"
                            :key="tab.key"
                            type="button"
                            role="tab"
                            :aria-selected="activeSection === tab.key"
                            :data-wb-section="tab.key"
                            class="wb-section-tab"
                            :class="{ 'is-active': activeSection === tab.key }"
                            @click="selectSection(tab.key)"
                        >
                            {{ tab.label }}
                        </button>
                    </div>
                    <select v-else v-model="activeSection" aria-label="工作台分区" class="wb-control wb-section-select">
                        <option v-for="tab in sectionTabs" :key="tab.key" :value="tab.key">{{ tab.label }}</option>
                    </select>
                </nav>

                <div class="wb-grid" :class="{
                    'wb-grid--single': singleSectionMode,
                    'wb-no-primary': !singleSectionMode && !hasPrimaryCard,
                    'wb-no-secondary': !singleSectionMode && !hasSecondaryCard
                }">
                    <div v-if="showPrimaryColumn" class="wb-column wb-column--primary" :style="primaryColumnStyle">
                        <workbench-card v-if="isCardDisplayed('pending')" card="pending" :title="admin ? '今日待处理' : '我的待办'"
                            :icon="List" :state="cards.pending" @retry="load('pending')">
                            <template #actions>
                                <select v-if="cards.pending.data?.length || pendingFilter !== 'all'" v-model="pendingFilter"
                                    aria-label="待处理筛选" class="wb-control wb-control--sm">
                                    <option value="all">全部类型</option>
                                    <option v-for="filter in pendingFilters" :key="filter.value" :value="filter.value">{{ filter.label }}</option>
                                </select>
                            </template>
                            <ul v-if="pendingRows.length" class="wb-rows">
                                <li v-for="item in pendingRows" :key="item.id" class="wb-row">
                                    <div class="wb-row-copy">
                                        <strong :title="item.title">{{ item.title }}</strong>
                                        <span v-if="item.date" class="wb-meta">{{ formatDateTime(item.date) }}</span>
                                    </div>
                                    <span class="wb-tag" :class="{ 'wb-danger': item.priority === 0, 'wb-warning': item.priority === 1 }">{{ item.status }}</span>
                                    <router-link :to="withReturn(item.target)" :data-workbench-trigger="item.id" class="wb-link wb-row-action">{{ item.source === 'friendlink' ? '去处理' : '查看' }}</router-link>
                                    <button v-if="item.todoId && can('todo', 'edit')" type="button" class="wb-link wb-row-action"
                                        :disabled="!!completing" @click="completeTodo(item)">完成</button>
                                </li>
                            </ul>
                            <p v-else class="wb-empty">
                                {{ pendingFilter === 'all' ? (admin ? '目前没有待处理事项' : '你目前没有未完成的待办') : '该类型暂无待处理事项' }}
                                <button v-if="pendingFilter !== 'all'" type="button" class="wb-link" @click="pendingFilter = 'all'">清除筛选</button>
                            </p>
                            <template v-if="pendingDestinations.length" #footer>
                                <div v-if="pendingFilter === 'all' && pendingDestinations.length > 1" ref="pendingWrapRef" class="wb-menu-wrap wb-menu-wrap--up">
                                    <button ref="pendingMenuTriggerRef" type="button" class="wb-link wb-footer-menu-trigger"
                                        aria-haspopup="menu" :aria-expanded="pendingMenuOpen"
                                        data-workbench-trigger="all-pending" @click="togglePendingMenu">
                                        查看全部 <span aria-hidden="true">▾</span>
                                    </button>
                                    <div v-if="pendingMenuOpen" ref="pendingMenuRef" class="wb-menu wb-menu--up" role="menu"
                                        aria-label="查看全部待处理来源" @keydown="onMenuKeydown($event, 'pending')">
                                        <router-link v-for="dest in pendingDestinations" :key="dest.key"
                                            role="menuitem" :to="withReturn(dest.target)"
                                            :data-workbench-trigger="'all-pending-' + dest.key"
                                            class="wb-menu-item" @click="closeMenus(false)">
                                            {{ dest.label }}
                                        </router-link>
                                    </div>
                                </div>
                                <router-link v-else-if="pendingDestination" :to="withReturn(pendingDestination.target)"
                                    data-workbench-trigger="all-pending" class="wb-link">
                                    查看全部{{ pendingDestinationLabel }} <span aria-hidden="true">›</span>
                                </router-link>
                            </template>
                        </workbench-card>

                        <workbench-card v-if="isCardDisplayed('bill')" card="bill" title="今日账单" :icon="Wallet"
                            :state="cards.bill" @retry="load('bill')">
                            <template #fixed>
                                <dl class="wb-totals">
                                    <div v-for="total in billTotals" :key="total.label">
                                        <dt>{{ total.label }}</dt>
                                        <dd :class="'wb-amount-' + total.tone">{{ total.text }}</dd>
                                    </div>
                                </dl>
                            </template>
                            <ul v-if="billRows.length" class="wb-rows">
                                <li v-for="row in billRows" :key="row.id" class="wb-row">
                                    <div class="wb-row-copy">
                                        <router-link :to="withReturn(recordTarget(menus.bill, { recordId: row.id }))"
                                            :data-workbench-trigger="'bill-' + row.id" class="wb-link wb-bill-title"
                                            :title="row.title">{{ row.title }}</router-link>
                                        <span class="wb-meta">{{ row.description }}</span>
                                    </div>
                                    <span class="wb-money" :class="'wb-amount-' + row.tone">{{ row.text }}</span>
                                </li>
                            </ul>
                            <p v-else class="wb-empty">今天还没有账单记录</p>
                            <template #footer>
                                <router-link :to="withReturn(menus.bill)" data-workbench-trigger="all-bills" class="wb-link">
                                    查看全部账单 <span aria-hidden="true">›</span>
                                </router-link>
                            </template>
                        </workbench-card>
                    </div>

                    <div v-if="showSecondaryColumn" class="wb-column wb-column--secondary" :style="secondaryColumnStyle">
                        <workbench-card v-if="isCardDisplayed('calendar')" card="calendar" :title="calendarTitle" :icon="Calendar"
                            :state="cards.calendar" @retry="load('calendar')">
                            <template #fixed>
                                <div v-if="compactCalendar" class="wb-week-compact">
                                    <strong>{{ calendarDate === today ? `今天 · ${shortTodayLabel}` : calendarDateLabel }}</strong>
                                    <span class="wb-meta">{{ selectedDayEvents.length ? `${selectedDayEvents.length} 项日程` : '暂无日程' }}</span>
                                </div>
                                <div v-else class="wb-week-strip" aria-label="本周日程概览">
                                    <div class="wb-week-head">
                                        <strong>{{ monthLabel }}</strong>
                                        <span class="wb-meta">本周</span>
                                    </div>
                                    <div class="wb-week-grid" role="group" aria-label="选择本周日期">
                                        <button v-for="day in weekDays" :key="day.date" type="button" class="wb-week-cell"
                                            :class="{ 'wb-event-day': day.hasEvent }"
                                            :aria-label="day.hasEvent ? `${day.date}，有日程` : day.date"
                                            :aria-current="day.date === today ? 'date' : undefined"
                                            :aria-pressed="day.date === calendarDate" @click="selectCalendarDate(day.date)">
                                            <span class="wb-week-name">{{ day.weekday }}</span>
                                            <span class="wb-week-num">{{ day.dayNum }}</span>
                                        </button>
                                    </div>
                                </div>
                            </template>
                            <ul v-if="selectedDayEvents.length" class="wb-rows">
                                <li v-for="event in selectedDayEvents" :key="event.key" class="wb-row">
                                    <div class="wb-row-copy"><strong :title="event.title">{{ event.title }}</strong></div>
                                    <router-link v-if="event.target" :to="withReturn(event.target)"
                                        :data-workbench-trigger="event.key" class="wb-link wb-row-action">查看</router-link>
                                </li>
                            </ul>
                            <p v-else class="wb-empty">{{ calendarDate === today ? '今天' : calendarDateLabel }}暂无日程</p>
                            <template #footer>
                                <router-link :to="withReturn(menus.calendar)" data-workbench-trigger="full-calendar" class="wb-link">
                                    查看日历 <span aria-hidden="true">›</span>
                                </router-link>
                            </template>
                        </workbench-card>

                        <workbench-card v-if="isCardDisplayed('reminder')" card="reminder" :title="admin ? '提醒' : '我的提醒'"
                            :icon="Bell" :state="cards.reminder" @retry="load('reminder')">
                            <template #actions>
                                <span v-if="cards.reminder.data?.length" class="wb-count-pill">未读 {{ cards.reminder.data.length }}</span>
                            </template>
                            <p v-if="!cards.reminder.data.length" class="wb-empty">你目前没有未读提醒</p>
                            <ul v-else class="wb-rows">
                                <li v-for="item in cards.reminder.data" :key="item.id" class="wb-row">
                                    <div class="wb-row-copy"><strong :title="item.title || '生活提醒'">{{ item.title || '生活提醒' }}</strong></div>
                                    <span v-if="item.sendTime" class="wb-meta wb-row-time">{{ formatDateTime(item.sendTime) }}</span>
                                </li>
                            </ul>
                            <template #footer>
                                <router-link :to="withReturn(menus.reminder)" data-workbench-trigger="all-reminders" class="wb-link">
                                    查看提醒 <span aria-hidden="true">›</span>
                                </router-link>
                            </template>
                        </workbench-card>

                        <workbench-card v-if="isCardDisplayed('shopping')" card="shopping" title="购物清单" :icon="ShoppingCart"
                            :state="cards.shopping" @retry="load('shopping')">
                            <template #actions>
                                <span v-if="cards.shopping.data" class="wb-count-pill">待购 {{ shoppingItems.length }}</span>
                                <select v-if="cards.shopping.data?.lists.length" v-model="shoppingFilter"
                                    aria-label="筛选购物清单" class="wb-control wb-control--sm wb-shopping-select">
                                    <option value="">全部清单</option>
                                    <option v-for="list in cards.shopping.data.lists" :key="list.id" :value="String(list.id)">{{ list.name }}</option>
                                </select>
                            </template>
                            <p v-if="!shoppingItems.length" class="wb-empty">
                                {{ shoppingFilter ? '这份清单暂无待购物品' : '暂无待购物品' }}
                                <button v-if="shoppingFilter" type="button" class="wb-link" @click="shoppingFilter = ''">清除筛选</button>
                            </p>
                            <ul v-else class="wb-rows">
                                <li v-for="item in shoppingItems" :key="item.id" class="wb-row">
                                    <div class="wb-row-copy"><strong :title="item.name">{{ item.name }}</strong></div>
                                    <span class="wb-meta wb-row-qty">× {{ item.quantity }}</span>
                                </li>
                            </ul>
                            <template #footer>
                                <router-link :to="withReturn(recordTarget(menus.shopping, shoppingFilter ? { listId: shoppingFilter } : {}))"
                                    data-workbench-trigger="all-shopping" class="wb-link">
                                    打开清单 <span aria-hidden="true">›</span>
                                </router-link>
                            </template>
                        </workbench-card>
                    </div>
                </div>
            </template>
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
const toolbarEl = ref(null)
const actionCenterRef = ref(null)
const moreWrapRef = ref(null)
const moreTriggerRef = ref(null)
const moreMenuRef = ref(null)
const pendingWrapRef = ref(null)
const pendingMenuTriggerRef = ref(null)
const pendingMenuRef = ref(null)

const moreMenuOpen = ref(false)
const pendingMenuOpen = ref(false)

const date = ref(dayjs())
const today = computed(() => date.value.format('YYYY-MM-DD'))
const shortTodayLabel = computed(() => new Intl.DateTimeFormat('zh-CN', { month: 'numeric', day: 'numeric', weekday: 'short' }).format(date.value.toDate()))
const monthLabel = computed(() => date.value.format('YYYY 年 M 月'))
const formatDateTime = value => dayjs(value).isValid() ? dayjs(value).format('MM-DD HH:mm') : value

const account = computed(() => String(store.getters.id))
const token = computed(() => store.getters.token)
const admin = computed(() => store.getters.roles.some(role => role === 'admin' || role === 'super'))
// 待办沿用服务端记录级权限，入口仍受下发菜单限制。
const can = (module, operation) => module === 'todo'
    ? Boolean(store.getters.id)
    : hasWorkbenchPermission(store.getters.permissions, `px:life:${module}:${operation}`)
const menuRevision = ref(0)
const menus = computed(() => {
    void menuRevision.value
    return getWorkbenchMenus(router)
})

// Viewport / container dimensions for exact v2 height budget & single-section threshold
const workbenchWidth = ref(typeof window !== 'undefined' ? window.innerWidth : 1440)
const workbenchHeight = ref(typeof window !== 'undefined' ? window.innerHeight - 86 : 814)
const toolbarHeight = ref(0)

const centerEntries = computed(() => ({
    todo: menus.value.todo,
    meal: recordTarget(menus.value.lifeManager, { tab: 'meal' }),
    shopping: menus.value.shopping,
    bookkeeping: menus.value.bill,
    diary: menus.value.diary,
    report: recordTarget(menus.value.lifeManager, { tab: 'report' })
}))
const capabilities = ref(false)
const capabilitiesReady = ref(false)
const centerDenied = ref(false)
const centerAllowed = computed(() => capabilities.value && !centerDenied.value && Object.values(centerEntries.value).some(Boolean))
const viewMode = ref(readViewMode())
const centerActive = computed(() => centerAllowed.value && viewMode.value === 'center')
const centerRestoreState = ref(null)

function readViewMode() {
    try {
        return localStorage.getItem('pnkx-home-view') === 'center' ? 'center' : 'classic'
    } catch {
        return 'classic'
    }
}
function toggleView() {
    if (!centerAllowed.value) return
    closeMenus(false)
    viewMode.value = centerActive.value ? 'classic' : 'center'
    if (history.state?.workbench?.entry === entry) {
        history.replaceState({
            ...history.state, workbench: { ...history.state.workbench, viewMode: viewMode.value }
        }, '')
    }
    try {
        localStorage.setItem('pnkx-home-view', viewMode.value)
    } catch { /* ignore */ }
}
function switchToCenter() {
    closeMenus(false)
    if (!centerActive.value) toggleView()
}

let capabilityRequest = 0
async function refreshCapabilities() {
    const request = ++capabilityRequest
    const allowed = await getFeatureCapabilities().then(data => data.actionCenterV2 === true, () => false)
    if (request === capabilityRequest) {
        capabilities.value = allowed
        capabilitiesReady.value = true
        restorePosition()
    }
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
const SECTION_ORDER = ['pending', 'bill', 'calendar', 'reminder', 'shopping']
const visibleCards = computed(() => SECTION_ORDER.filter(showCard))
const primaryVisibleCards = computed(() => ['pending', 'bill'].filter(showCard))
const secondaryVisibleCards = computed(() => ['calendar', 'reminder', 'shopping'].filter(showCard))
const hasPrimaryCard = computed(() => primaryVisibleCards.value.length > 0)
const hasSecondaryCard = computed(() => secondaryVisibleCards.value.length > 0)

// Measure whether container width (<760px) or height (shortest card <144px) requires single-section mode
const isCompactWidth = computed(() => workbenchWidth.value > 0 && workbenchWidth.value < 760)
const availableGridHeight = computed(() => {
    const toolbarSpace = toolbarHeight.value ? toolbarHeight.value + 12 : 0
    return Math.max(0, workbenchHeight.value - 32 - toolbarSpace)
})
const isShortHeight = computed(() => {
    if (!workbenchHeight.value) return false
    const gridH = availableGridHeight.value
    const pWeights = { pending: 54, bill: 46 }
    const sWeights = { calendar: 40, reminder: 30, shopping: 30 }
    const minCardHeight = (keys, weights) => {
        if (!keys.length) return Infinity
        const totalGap = (keys.length - 1) * 12
        const sumW = keys.reduce((acc, k) => acc + weights[k], 0)
        const minW = Math.min(...keys.map(k => weights[k]))
        return ((gridH - totalGap) * minW) / sumW
    }
    const shortest = Math.min(
        minCardHeight(primaryVisibleCards.value, pWeights),
        minCardHeight(secondaryVisibleCards.value, sWeights)
    )
    return shortest < 144
})
const singleSectionMode = computed(() => visibleCards.value.length > 1 && (isCompactWidth.value || isShortHeight.value))
const showSectionSelect = computed(() => workbenchWidth.value > 0 && workbenchWidth.value < 460)
const compactCalendar = computed(() => !singleSectionMode.value && (availableGridHeight.value < 620 || workbenchWidth.value < 960))

const sectionTabs = computed(() => {
    const labels = {
        pending: admin.value ? '待处理' : '待办',
        bill: '账单',
        calendar: '日程',
        reminder: '提醒',
        shopping: '购物'
    }
    return visibleCards.value.map(key => ({ key, label: labels[key] }))
})
const activeSection = ref('pending')
watch(visibleCards, list => {
    if (list.length && !list.includes(activeSection.value)) {
        activeSection.value = list[0]
    }
}, { immediate: true })

function selectSection(key) {
    closeMenus(false)
    activeSection.value = key
}

const isCardDisplayed = key => showCard(key) && (!singleSectionMode.value || activeSection.value === key)
const showPrimaryColumn = computed(() => singleSectionMode.value
    ? primaryVisibleCards.value.includes(activeSection.value)
    : hasPrimaryCard.value)
const showSecondaryColumn = computed(() => singleSectionMode.value
    ? secondaryVisibleCards.value.includes(activeSection.value)
    : hasSecondaryCard.value)

function buildColumnRowStyle(keys, weights) {
    if (singleSectionMode.value || keys.length <= 1) {
        return { gridTemplateRows: 'minmax(0, 1fr)' }
    }
    return { gridTemplateRows: keys.map(k => `minmax(0, ${weights[k]}fr)`).join(' ') }
}
const primaryColumnStyle = computed(() => buildColumnRowStyle(primaryVisibleCards.value, { pending: 54, bill: 46 }))
const secondaryColumnStyle = computed(() => buildColumnRowStyle(secondaryVisibleCards.value, { calendar: 40, reminder: 30, shopping: 30 }))

// Authorized top actions -> primary + wide secondary + "更多" menu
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
const primaryAction = computed(() => actions.value[0] || null)
const secondaryAction = computed(() => {
    if (isCompactWidth.value) return null
    return actions.value.slice(1).find(item => item.id === 'bill-add' || item.id === 'todo-add') || null
})
const moreActions = computed(() => {
    const shownIds = new Set([primaryAction.value?.id, secondaryAction.value?.id].filter(Boolean))
    return actions.value.filter(item => !shownIds.has(item.id))
})

// Pending card data & multi-destination menu
const pendingFilter = ref('all')
const pendingFilters = computed(() => [
    { value: 'todo', label: '待办事项', allowed: menus.value.todo },
    { value: 'message', label: '待查阅留言', allowed: admin.value && menus.value.message },
    { value: 'friendlink', label: '待审核友链', allowed: admin.value && menus.value.friendlink },
    { value: 'notice', label: '未读通知', allowed: admin.value && menus.value.notice && menus.value.noticeDetail }
].filter(filter => filter.allowed))
watch(pendingFilters, filters => {
    if (pendingFilter.value !== 'all' && !filters.some(filter => filter.value === pendingFilter.value)) {
        pendingFilter.value = 'all'
    }
})
const pendingRows = computed(() => (cards.pending.data || []).filter(item => {
    const source = item.source || item.kind
    return pendingFilters.value.some(filter => filter.value === source) &&
        router.resolve(item.target).matched.some(record => record.meta.viewPath) &&
        (pendingFilter.value === 'all' || source === pendingFilter.value)
}).slice(0, 4))
const pendingDestinations = computed(() => {
    const { todo, message, friendlink, notice } = menus.value
    const list = []
    if (todo) list.push({ key: 'todo', label: '待办列表', target: todo })
    if (admin.value && message) list.push({ key: 'message', label: '留言列表', target: message })
    if (admin.value && friendlink) list.push({ key: 'friendlink', label: '友链列表', target: friendlink })
    if (admin.value && notice) list.push({ key: 'notice', label: '通知列表', target: notice })
    return list
})
const pendingDestination = computed(() => pendingFilter.value === 'all'
    ? pendingDestinations.value[0]
    : pendingDestinations.value.find(destination => destination.key === pendingFilter.value))
const pendingDestinationLabel = computed(() => pendingDestination.value?.label.replace(/列表$/, ''))

// Bill card data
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

const selectedCalendarDate = ref('')
const calendarDate = computed(() => selectedCalendarDate.value || today.value)
const calendarDateLabel = computed(() => dayjs(calendarDate.value).format('M月D日'))
const calendarTitle = computed(() => calendarDate.value === today.value ? '今日日程' : `日程 · ${calendarDateLabel.value}`)
const calendarEvents = computed(() => (cards.calendar.data || []).filter(event => {
    const module = ({
        todo: 'todo', bookkeeping: 'bill', commemoration: 'commemoration', menstruation: 'menstruation',
        meal_plan: 'lifeManager', shopping_plan: 'shopping', reading_goal: 'book', life_report: 'lifeManager'
    })[event.sourceType]
    return !module || (menus.value[module] && !cards[module]?.denied)
}))
const eventDateSet = computed(() => new Set(calendarEvents.value.map(event => String(event.date || '').slice(0, 10)).filter(Boolean)))
const weekDays = computed(() => {
    const names = ['一', '二', '三', '四', '五', '六', '日']
    const offset = (date.value.day() + 6) % 7
    const monday = date.value.subtract(offset, 'day')
    return names.map((weekday, idx) => {
        const d = monday.add(idx, 'day')
        const dateStr = d.format('YYYY-MM-DD')
        return {
            weekday,
            date: dateStr,
            dayNum: d.date(),
            hasEvent: eventDateSet.value.has(dateStr)
        }
    })
})
const selectedDayEvents = computed(() => calendarEvents.value.filter(event => event.date?.slice(0, 10) === calendarDate.value)
    .map((event, index) => ({
        title: event.title,
        key: `event-${event.sourceType}-${event.sourceId}-${index}`,
        target: event.sourceType === 'todo' ? recordTarget(menus.value.todo, { id: event.sourceId }) :
            event.sourceType === 'bookkeeping' ? recordTarget(menus.value.bill, { recordId: event.sourceId }) :
                event.sourceType === 'life_report' ? recordTarget(menus.value.lifeManager, { tab: 'report', historyId: event.sourceId }) : null
    })))

function selectCalendarDate(value) {
    if (calendarDate.value === value) return
    selectedCalendarDate.value = value === today.value ? '' : value
    root.value?.querySelector('[data-wb-scroll="calendar"]')?.scrollTo(0, 0)
}

// Shopping card data
const shoppingFilter = ref('')
const shoppingItems = computed(() => (cards.shopping.data?.items || []).filter(item => !shoppingFilter.value || String(item.listId) === shoppingFilter.value))

// Accessible menu handlers
function toggleMoreMenu() {
    pendingMenuOpen.value = false
    moreMenuOpen.value = !moreMenuOpen.value
    if (moreMenuOpen.value) {
        nextTick(() => moreMenuRef.value?.querySelector('[role="menuitem"]')?.focus({ preventScroll: true }))
    }
}
function togglePendingMenu() {
    moreMenuOpen.value = false
    pendingMenuOpen.value = !pendingMenuOpen.value
    if (pendingMenuOpen.value) {
        nextTick(() => pendingMenuRef.value?.querySelector('[role="menuitem"]')?.focus({ preventScroll: true }))
    }
}
function closeMenus(restoreFocus = false) {
    const wasMore = moreMenuOpen.value
    const wasPending = pendingMenuOpen.value
    moreMenuOpen.value = false
    pendingMenuOpen.value = false
    if (restoreFocus) {
        if (wasMore) moreTriggerRef.value?.focus({ preventScroll: true })
        else if (wasPending) pendingMenuTriggerRef.value?.focus({ preventScroll: true })
    }
}
function onMenuKeydown(event, kind) {
    const container = kind === 'more' ? moreMenuRef.value : pendingMenuRef.value
    if (event.key === 'Escape') {
        event.preventDefault()
        closeMenus(true)
        return
    }
    if (!container) return
    const items = [...container.querySelectorAll('[role="menuitem"]')]
    if (!items.length) return
    const idx = items.indexOf(document.activeElement)
    if (event.key === 'ArrowDown') {
        event.preventDefault()
        items[(idx + 1) % items.length]?.focus({ preventScroll: true })
    } else if (event.key === 'ArrowUp') {
        event.preventDefault()
        items[(idx - 1 + items.length) % items.length]?.focus({ preventScroll: true })
    } else if (event.key === 'Home') {
        event.preventDefault()
        items[0]?.focus({ preventScroll: true })
    } else if (event.key === 'End') {
        event.preventDefault()
        items[items.length - 1]?.focus({ preventScroll: true })
    }
}
function handleDocumentClick(event) {
    if (moreMenuOpen.value && !moreWrapRef.value?.contains(event.target)) {
        moreMenuOpen.value = false
    }
    if (pendingMenuOpen.value && !pendingWrapRef.value?.contains(event.target)) {
        pendingMenuOpen.value = false
    }
}
function handleDocumentKeydown(event) {
    if (event.key === 'Escape' && (moreMenuOpen.value || pendingMenuOpen.value)) {
        event.preventDefault()
        closeMenus(true)
    }
}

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

// Detail return state persistence (inner scroll position + section + filters + trigger focus)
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
    const cardKey = trigger.closest('[data-card]')?.dataset.card || (centerActive.value ? 'center' : null)
    const innerScroller = trigger.closest('[data-wb-scroll]') ||
        (cardKey ? root.value?.querySelector(`[data-wb-scroll="${cardKey}"]`) : null)
    const centerSnap = centerActive.value ? actionCenterRef.value?.getReturnSnapshot?.() : null
    history.replaceState({
        ...history.state,
        mobileHome: null,
        workbench: {
            entry,
            account: account.value,
            viewMode: viewMode.value,
            section: activeSection.value,
            single: singleSectionMode.value,
            centerState: centerSnap,
            pendingFilter: pendingFilter.value,
            shoppingFilter: shoppingFilter.value,
            calendarDate: selectedCalendarDate.value,
            scroll: innerScroller ? innerScroller.scrollTop : 0,
            trigger: trigger.dataset.workbenchTrigger,
            card: cardKey
        }
    }, '')
}
function restorePosition() {
    nextTick(() => {
        if (!restore || !root.value || route.path !== '/index') return
        if (restore.viewMode === 'center') {
            if (!capabilitiesReady.value) return
            if (centerActive.value && (!actionCenterRef.value?.hasSettled || actionCenterRef.value.loading)) return
        }
        if (restore.card && restore.card !== 'center' && cards[restore.card]?.loading) return
        // Ensure target section is selected before querying DOM in single-section mode
        if (restore.viewMode !== 'center' && singleSectionMode.value) {
            const targetSec = (restore.card && visibleCards.value.includes(restore.card))
                ? restore.card
                : (restore.section && visibleCards.value.includes(restore.section) ? restore.section : null)
            if (targetSec && activeSection.value !== targetSec) {
                activeSection.value = targetSec
                nextTick(applyRestoredScrollAndFocus)
                return
            }
        }
        applyRestoredScrollAndFocus()
    })
}
function applyRestoredScrollAndFocus() {
    if (!restore || !root.value || route.path !== '/index') return
    const cardKey = restore.card
    const scroller = cardKey ? root.value.querySelector(`[data-wb-scroll="${cardKey}"]`) : null
    if (scroller && typeof restore.scroll === 'number') {
        scroller.scrollTop = restore.scroll
    }
    const trigger = (restore.single && !singleSectionMode.value && cardKey !== 'center') ? null :
        Array.from(root.value.querySelectorAll('[data-workbench-trigger]'))
            .find(element => element.dataset.workbenchTrigger === restore.trigger && element.getClientRects().length > 0)
    const cardHeading = cardKey === 'center' ? root.value.querySelector('[data-wb-center-heading]') :
        cardKey && document.getElementById(`workbench-${cardKey}`)
    const focusTarget = trigger || (cardHeading?.getClientRects().length ? cardHeading : root.value)
    focusTarget.focus({ preventScroll: true })
    restore = null
}
function readReturnSnapshot() {
    const { workbench, mobileHome } = history.state || {}
    if (workbench?.account === account.value) return workbench
    if (mobileHome?.account !== account.value) return null
    const sections = { todo: 'pending', bill: 'bill', reminder: 'reminder', shopping: 'shopping' }
    const center = mobileHome.center
    return {
        entry,
        account: account.value,
        viewMode: mobileHome.viewMode,
        section: sections[mobileHome.section],
        card: mobileHome.card === 'center' ? 'center' : sections[mobileHome.card],
        shoppingFilter: mobileHome.shoppingFilter === '__all__' ? '' : mobileHome.shoppingFilter,
        centerState: center && { ...center, space: center.groupId ?? 'personal' }
    }
}
function enter() {
    if (route.path !== '/index') return
    closeMenus(false)
    const lastDate = today.value
    date.value = dayjs()
    if (lastDate !== today.value) {
        selectedCalendarDate.value = ''
        for (const key of ['pending', 'bill', 'calendar']) cards[key].data = null
    }
    const saved = readReturnSnapshot()
    if (saved) {
        entry = saved.entry
        restore = saved
        viewMode.value = saved.viewMode || 'classic'
        const source = saved.pendingFilter === 'review' ? saved.trigger?.split('-')[0] : saved.pendingFilter
        pendingFilter.value = pendingFilters.value.some(filter => filter.value === source) ? source : 'all'
        shoppingFilter.value = saved.shoppingFilter ?? ''
        selectedCalendarDate.value = weekDays.value.some(day => day.date === saved.calendarDate) ? saved.calendarDate : ''
        if (saved.section && visibleCards.value.includes(saved.section)) {
            activeSection.value = saved.section
        }
        centerRestoreState.value = saved.centerState || null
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
    capabilitiesReady.value = false
    centerDenied.value = false
    restore = null
    centerRestoreState.value = null
    entry = createEntry()
    viewMode.value = readViewMode()
    pendingFilter.value = 'all'
    shoppingFilter.value = ''
    selectedCalendarDate.value = ''
    completing.value = null
    closeMenus(false)
    for (const card of Object.values(cards)) Object.assign(card, emptyCard(), { request: card.request + 1 })
    if (getToken()) {
        refreshAvailable()
        refreshCapabilities()
    }
})

let capabilityTimer
let layoutObserver = null
function measureContainer() {
    if (!root.value) return
    const style = getComputedStyle(root.value)
    const padX = parseFloat(style.paddingLeft || '0') + parseFloat(style.paddingRight || '0')
    workbenchWidth.value = Math.max(0, root.value.clientWidth - padX)
    workbenchHeight.value = root.value.clientHeight
    toolbarHeight.value = toolbarEl.value?.offsetHeight || 0
}

watch(toolbarEl, measureContainer, { flush: 'post' })

onMounted(() => {
    refreshCapabilities()
    capabilityTimer = setInterval(() => {
        if (route.path === '/index') refreshCapabilities()
    }, 30000)
    document.addEventListener('click', handleDocumentClick)
    document.addEventListener('keydown', handleDocumentKeydown)
    if (typeof ResizeObserver !== 'undefined') {
        layoutObserver = new ResizeObserver(measureContainer)
        if (root.value) layoutObserver.observe(root.value)
        if (toolbarEl.value) layoutObserver.observe(toolbarEl.value)
    }
    nextTick(measureContainer)
})
onActivated(() => {
    nextTick(() => {
        measureContainer()
        enter()
    })
})
onBeforeUnmount(() => {
    capabilityRequest++
    clearInterval(capabilityTimer)
    document.removeEventListener('click', handleDocumentClick)
    document.removeEventListener('keydown', handleDocumentKeydown)
    layoutObserver?.disconnect()
    layoutObserver = null
    for (const card of Object.values(cards)) card.request++
})
</script>

<style src="./homepage/workbench/workbench.scss" lang="scss"></style>
