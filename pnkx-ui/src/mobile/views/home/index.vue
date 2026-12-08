<template>
    <div ref="homePage" class="home-page" :class="{ 'home-page--wide': isWideHome, 'home-page--narrow': !isWideHome }" @click.capture="rememberHomeTrigger">
        <!-- 问候头部：问候语 + 日期 + 视图切换 / 搜索 / 提醒 / 快捷菜单 -->
        <header class="home-hero">
            <div class="home-hero__text">
                <div class="home-hero__row" tabindex="-1">{{ greetingText }}，{{ nickName }}</div>
                <div class="home-hero__date">{{ todayDate }}</div>
            </div>
            <div class="home-hero__actions">
                <button
                    v-if="centerAllowed && token"
                    type="button"
                    class="home-hero__chip"
                    @click="toggleHomeView"
                >
                    {{ centerActive ? '返回生活工作台' : '行动中心' }}
                </button>
                <button type="button" class="home-hero__btn" aria-label="搜索" data-home-trigger="search" @click="navigateToSearch">
                    <van-icon name="search" />
                </button>
                <button type="button" class="home-hero__btn" aria-label="提醒" data-home-trigger="reminder" @click="navigateToReminder">
                    <img :src="iconUrl('tongzhi')" class="home-hero__bell-icon" alt="">
                    <span v-if="unreadCount > 0" class="home-hero__badge">{{ unreadCount > 99 ? '99+' : unreadCount }}</span>
                </button>
                <div ref="quickWrap" class="home-quick-wrap">
                    <button
                        ref="quickTrigger"
                        type="button"
                        class="home-hero__btn home-hero__btn--primary"
                        aria-label="快捷菜单"
                        data-home-trigger="quick-menu"
                        aria-haspopup="menu"
                        :aria-expanded="quickMenuOpen"
                        @click="toggleQuickMenu"
                    >
                        <span aria-hidden="true">{{ quickMenuOpen ? '×' : '+' }}</span>
                    </button>
                    <div
                        v-if="quickMenuOpen"
                        ref="quickMenu"
                        class="home-quick-menu"
                        role="menu"
                        aria-label="快捷操作菜单"
                        @keydown="onQuickMenuKeydown"
                    >
                        <button
                            v-for="action in fabActions"
                            :key="action.key"
                            type="button"
                            role="menuitem"
                            class="home-quick-menu__item"
                            @click="handleFabAction(action)"
                            data-home-trigger="quick-menu"
                        >
                            <span class="home-quick-menu__icon">
                                <span v-if="action.key === 'ai'" class="home-quick-menu__ai">AI</span>
                                <img v-else :src="iconUrl(action.icon)" alt="">
                            </span>
                            <span>{{ action.label }}</span>
                        </button>
                        <div class="home-quick-menu__divider" role="separator"></div>
                        <button
                            v-if="centerAllowed && token"
                            type="button"
                            role="menuitem"
                            class="home-quick-menu__item home-quick-menu__item--accent"
                            @click="closeQuickMenu(true); toggleHomeView()"
                        >
                            <span>{{ centerActive ? '返回生活首页' : '切换到行动中心' }}</span>
                        </button>
                        <button
                            type="button"
                            role="menuitem"
                            class="home-quick-menu__item"
                            @click="closeQuickMenu(true); refreshAll()"
                        >
                            <span>刷新首页</span>
                        </button>
                    </div>
                </div>
            </div>
        </header>

        <!-- 窄屏（<600px）原版视图分区选择器 -->
        <div v-if="!centerActive && !isWideHome" class="home-section-bar">
            <label for="m-home-section-select" class="home-sr-only">首页分区</label>
            <select
                id="m-home-section-select"
                v-model="activeMobileSection"
                aria-label="首页分区"
                class="home-section-select"
                @change="userSelectedMobileSection = true"
            >
                <option v-for="sec in mobileSections" :key="sec.key" :value="sec.key">
                    {{ sec.label }}
                </option>
            </select>
        </div>

        <!-- 内容舞台：严格填满剩余视口高度，外层零滚动 -->
        <van-pull-refresh v-model="refreshing" class="home-pull" success-text="已刷新" @refresh="refreshAll">
            <div :class="['home-stage', centerActive ? 'home-stage--center' : 'home-stage--classic']"
                @touchstart.passive="startCardTouch" @touchmove.passive="keepCardTouch">
                <!-- 行动中心视图（功能开关关闭时回落原版） -->
                <feature-gate v-if="token && centerActive" feature="actionCenterV2">
                    <action-center ref="actionCenter" :initial-state="centerReturnState"
                        @ready="restoreHomePosition" @navigate-from-menu="rememberCenterMenu" @forbidden="onCenterForbidden" />
                </feature-gate>

                <!-- 原版视图 -->
                <div
                    v-show="!centerActive"
                    class="home-body"
                    :class="{ 'home-body--with-notice': hasNotice && isWideHome, 'home-body--single': !isWideHome }"
                >
                    <!-- 通知公告轮播 -->
                    <section
                        v-if="hasNotice"
                        v-show="isWideHome || activeMobileSection === 'notice'"
                        class="m-card home-notice"
                        data-m-section="notice"
                    >
                        <div class="home-head">
                            <span class="home-head__icon home-head__icon--notice"><img :src="iconUrl('gonggao')" alt=""></span>
                            <span class="home-head__title" data-home-heading tabindex="-1">通知公告</span>
                            <div class="home-notice__dots">
                                <span
                                    v-for="(item, index) in noticeList"
                                    :key="index"
                                    class="home-notice__dot"
                                    :class="{ 'home-notice__dot--active': current === index }"
                                ></span>
                            </div>
                        </div>
                        <div class="home-notice__body">
                            <van-swipe
                                class="home-notice__swipe"
                                :autoplay="5000"
                                :duration="500"
                                :loop="true"
                                :show-indicators="false"
                                @change="onNoticeChange"
                            >
                                <van-swipe-item v-for="(item, index) in noticeList" :key="index">
                                    <div class="home-notice__card" role="button" tabindex="0" @click="handleOpenNotice(item)"
                                        @keydown.enter.prevent="handleOpenNotice(item)" @keydown.space.prevent="handleOpenNotice(item)">
                                        <div v-if="item.firstPicture" class="home-notice__img">
                                            <img :src="noticeImage(item.firstPicture)" alt="">
                                        </div>
                                        <div v-else class="home-notice__img home-notice__img--placeholder">{{ item.remark || '公告' }}</div>
                                        <div class="home-notice__info">
                                            <div class="home-notice__top">
                                                <span v-if="item.remark" class="home-notice__tag">{{ item.remark }}</span>
                                                <span class="home-notice__title">{{ item.noticeTitle }}</span>
                                            </div>
                                            <div class="home-notice__content">{{ item.noticeContent }}</div>
                                        </div>
                                    </div>
                                </van-swipe-item>
                            </van-swipe>
                        </div>
                    </section>

                    <!-- 宽屏双列 / 窄屏单卡：左列（今日待办 + 今日账单）、右列（今日提醒 + 购物摘要） -->
                    <div v-show="isWideHome || activeMobileSection !== 'notice'" class="home-columns"
                        :class="{ 'home-columns--single': !isWideHome }">
                        <div v-show="isWideHome || activeMobileSection === 'todo' || activeMobileSection === 'bill'" class="home-col home-col--left">
                            <!-- 今日待办 -->
                            <section
                                v-show="isWideHome || activeMobileSection === 'todo'"
                                class="m-card home-card home-todo"
                                data-m-section="todo"
                            >
                                <div class="home-head">
                                    <span class="home-head__icon home-head__icon--todo"><img :src="iconUrl('daiban')" alt=""></span>
                                    <span class="home-head__title" data-home-heading tabindex="-1">今日待办</span>
                                    <span class="home-todo__count">{{ (toDoList || []).length }}</span>
                                </div>
                                <div class="home-card__scroll" data-home-scroll="todo">
                                    <div v-if="(toDoList || []).length > 0" class="home-todo__list">
                                        <div v-for="todo in toDoList" :key="todo.id" class="home-todo__item" role="link" tabindex="0"
                                            :data-home-trigger="'todo-' + todo.id" @click="openTodo(todo)"
                                            @keydown.enter.prevent="$event.currentTarget.click()">
                                            <span class="home-todo__checkbox">
                                                <span class="home-todo__circle"></span>
                                            </span>
                                            <div class="home-todo__content">
                                                <div class="home-todo__title">{{ todo.content }}</div>
                                                <div v-if="todo.remark" class="home-todo__note">{{ todo.remark }}</div>
                                            </div>
                                        </div>
                                    </div>
                                    <div v-else class="home-card__empty">今天暂无待办事项</div>
                                </div>
                                <div class="home-card__footer">
                                    <button type="button" class="home-card__link" data-home-trigger="all-todos" @click="handleClickToDoList">查看待办 ›</button>
                                </div>
                            </section>

                            <!-- 今日账单 -->
                            <section
                                v-show="isWideHome || activeMobileSection === 'bill'"
                                class="m-card home-card home-bill"
                                data-m-section="bill"
                            >
                                <div class="home-head">
                                    <span class="home-head__icon home-head__icon--bill"><img :src="iconUrl('jizhang')" alt=""></span>
                                    <span class="home-head__title" data-home-heading tabindex="-1">今日账单</span>
                                </div>
                                <div class="home-card__scroll home-bill__body" data-home-scroll="bill">
                                    <record-list :record-list="billList" />
                                </div>
                                <div class="home-card__footer">
                                    <button type="button" class="home-card__link" data-home-trigger="all-bills" @click="navigateToBookkeeping">查看账本 ›</button>
                                </div>
                            </section>
                        </div>

                        <div v-show="isWideHome || activeMobileSection === 'reminder' || activeMobileSection === 'shopping'" class="home-col home-col--right" :class="{ 'home-col--single-card': isWideHome && !token }">
                            <!-- 今日提醒聚合卡（纪念日 / 情侣卡 / 经期 / 今日时间线） -->
                            <section
                                v-show="isWideHome || activeMobileSection === 'reminder'"
                                class="m-card home-card home-reminder"
                                data-m-section="reminder"
                            >
                                <div class="home-head">
                                    <span class="home-head__icon home-head__icon--reminder"><img :src="iconUrl('naozhong')" alt=""></span>
                                    <span class="home-head__title" data-home-heading tabindex="-1">今日提醒</span>
                                </div>
                                <div class="home-card__scroll" data-home-scroll="reminder">
                                    <template v-if="hasReminders">
                                        <div v-if="(reminderCommemorationDays || []).length > 0" class="home-reminder__group">
                                            <div
                                                v-for="item in reminderCommemorationDays"
                                                :key="'commemoration-' + item.name"
                                                class="home-reminder__item"
                                                role="link" tabindex="0" :data-home-trigger="'commemoration-' + item.name"
                                                @keydown.enter.prevent="$event.currentTarget.click()"
                                                @click="navigateToCommemoration"
                                            >
                                                <span class="home-reminder__icon home-reminder__icon--commemoration"><img :src="iconUrl('date')" alt=""></span>
                                                <div class="home-reminder__content">
                                                    <div class="home-reminder__title">{{ item.name }}</div>
                                                    <div class="home-reminder__desc">{{ commemorationDesc(item) }}</div>
                                                </div>
                                                <div class="home-reminder__action">
                                                    <span class="home-reminder__days">{{ item.daysLeft }}天</span>
                                                    <van-icon name="arrow" class="home-reminder__arrow" />
                                                </div>
                                            </div>
                                        </div>

                                        <div v-if="(reminderCards || []).length > 0" class="home-reminder__group">
                                            <div
                                                v-for="item in reminderCards"
                                                :key="'card-' + (item.createTime || '') + '-' + item.title"
                                                class="home-reminder__item"
                                                role="link" tabindex="0" :data-home-trigger="'card-' + item.title"
                                                @keydown.enter.prevent="$event.currentTarget.click()"
                                                @click="navigateToCard"
                                            >
                                                <span class="home-reminder__icon home-reminder__icon--card"><img :src="iconUrl('aixin')" alt=""></span>
                                                <div class="home-reminder__content">
                                                    <div class="home-reminder__title">{{ item.title }}</div>
                                                    <div class="home-reminder__desc">{{ item.description }}</div>
                                                </div>
                                                <div class="home-reminder__action">
                                                    <span v-if="item.confirm !== true" class="home-reminder__status home-reminder__status--pending">待确认</span>
                                                    <span v-else-if="item.score === null || item.score === 0" class="home-reminder__status home-reminder__status--scoring">待评分</span>
                                                    <van-icon name="arrow" class="home-reminder__arrow" />
                                                </div>
                                            </div>
                                        </div>

                                        <div v-if="reminderMenstruation && reminderMenstruation.length > 0" class="home-reminder__group">
                                            <div class="home-reminder__item" role="link" tabindex="0" data-home-trigger="menstruation"
                                                @click="navigateToMenstruation" @keydown.enter.prevent="$event.currentTarget.click()">
                                                <span class="home-reminder__icon home-reminder__icon--menstruation"><img :src="iconUrl('yimazhushou')" alt=""></span>
                                                <div class="home-reminder__content">
                                                    <div class="home-reminder__title">姨妈提醒</div>
                                                    <div v-if="menstruationAssistantSetting.state === 'zjjq'" class="home-reminder__desc" v-html="menstruation"></div>
                                                    <div v-if="menstruationAssistantSetting.state === 'whyl'" class="home-reminder__desc">
                                                        孕{{ pregnancy[0] }}周{{ pregnancy[1] }}天，已经{{ pregnancy[2] }}
                                                    </div>
                                                </div>
                                                <div class="home-reminder__action">
                                                    <van-icon name="arrow" class="home-reminder__arrow" />
                                                </div>
                                            </div>
                                        </div>

                                        <div v-if="todayTimeline.length > 0" class="home-reminder__group">
                                            <div
                                                v-for="item in todayTimeline"
                                                :key="item.sourceType + '-' + item.sourceId"
                                                class="home-reminder__item"
                                                :role="item.appRoute ? 'link' : undefined" :tabindex="item.appRoute ? 0 : undefined"
                                                :data-home-trigger="'timeline-' + item.sourceType + '-' + item.sourceId"
                                                @keydown.enter.prevent="$event.currentTarget.click()"
                                                @click="navigateTimeline(item)"
                                            >
                                                <span class="home-reminder__icon home-reminder__icon--timeline">📅</span>
                                                <div class="home-reminder__content">
                                                    <div class="home-reminder__title">{{ item.title }}</div>
                                                    <div class="home-reminder__desc">{{ timelineType(item.sourceType) }}</div>
                                                </div>
                                                <div class="home-reminder__action">
                                                    <van-icon name="arrow" class="home-reminder__arrow" />
                                                </div>
                                            </div>
                                        </div>
                                    </template>
                                    <div v-else class="home-card__empty">今天暂无提醒与日程</div>
                                </div>
                                <div class="home-card__footer">
                                    <button type="button" class="home-card__link" data-home-trigger="all-reminders" @click="navigateToReminder">查看提醒 ›</button>
                                    <button v-if="hasCalendarRoute" type="button" class="home-card__link" data-home-trigger="all-calendar" @click="navigateToCalendar">查看日历 ›</button>
                                </div>
                            </section>

                            <!-- 购物清单摘要 -->
                            <div
                                v-if="token"
                                v-show="isWideHome || activeMobileSection === 'shopping'"
                                class="home-shopping-slot"
                                data-m-section="shopping"
                            >
                                <home-shopping-summary ref="homeShopping" />
                            </div>
                        </div>
                    </div>
                </div>
            </div>
        </van-pull-refresh>
    </div>
</template>

<script>
import { listNotice } from '@/api/system/notice'
import { listRecord } from '@/api/px/life/bookkeeping/record'
import { countUnread, getTodayReminders } from '@/api/px/life/reminder'
import { uniappPathToMobile } from '@/mobile/router/map'
import { iconUrl } from '@/mobile/utils/icons'
import { showDialog, showToast } from '@/mobile/utils/ui'
import { getFeatureCapabilities } from '@/utils/featureCapabilities'
import { hasWorkbenchPermission } from '@/views/homepage/workbench/routes'
import ActionCenter from './components/ActionCenter.vue'
import HomeShoppingSummary from './components/HomeShoppingSummary.vue'
import RecordList from './components/RecordList.vue'

function readCachedJson(key) {
    try {
        const value = JSON.parse(localStorage.getItem(key) || '[]')
        return Array.isArray(value) ? value : []
    } catch (e) {
        return []
    }
}

export default {
    name: 'MHome',
    components: { ActionCenter, HomeShoppingSummary, RecordList },
    data() {
        return {
            viewMode: localStorage.getItem('pnkx-home-view') === 'center' ? 'center' : 'classic',
            centerAllowed: false,
            centerDenied: false,
            centerChecked: false,
            centerReturnState: null,
            pendingHomeReturn: null,
            homeDataReady: false,
            cardTouchStartedScrolled: false,
            centerTimer: null,
            current: 0,
            nowTime: this.$parseTime(new Date()),
            noticeList: readCachedJson('homepageNoticeList'),
            menstruation: '',
            pregnancy: [0, 0, ''],
            menstruationLabel: '',
            menstruationAssistantSetting: {
                state: '',
                cycle: undefined,
                duration: undefined
            },
            toDoList: [],
            billList: [],
            quickMenuOpen: false,
            activeMobileSection: 'todo',
            userSelectedMobileSection: false,
            viewportWidth: typeof window !== 'undefined' ? window.innerWidth : 390,
            fabActions: [
                { key: 'ai', label: 'AI助手', path: '/m/ai/chat', icon: '' },
                { key: 'diary', label: '写日记', path: '/m/diary/edit', icon: 'edit' },
                { key: 'todo', label: '记待办', path: '/m/todo/edit', icon: 'daiban' },
                { key: 'bookkeeping', label: '记一笔', path: '/m/bookkeeping/record/add', icon: 'jizhang' }
            ],
            reminderData: null,
            unreadCount: 0,
            refreshing: false
        }
    },
    computed: {
        isWideHome() {
            return this.viewportWidth >= 600
        },
        hasNotice() {
            return (this.noticeList || []).length > 0
        },
        mobileSections() {
            const list = []
            if (this.hasNotice) list.push({ key: 'notice', label: '通知公告' })
            list.push({ key: 'todo', label: `今日待办${(this.toDoList || []).length ? `（${this.toDoList.length}）` : ''}` })
            list.push({ key: 'bill', label: '今日账单' })
            list.push({ key: 'reminder', label: '今日提醒' })
            if (this.token) list.push({ key: 'shopping', label: '购物摘要' })
            return list
        },
        hasCalendarRoute() {
            return this.$router.resolve('/m/calendar').matched.length > 0
        },
        centerActive() {
            return this.centerAllowed && this.viewMode === 'center'
        },
        token() {
            return this.$store.getters.token
        },
        nickName() {
            return this.$store.getters.nickName || this.$store.getters.name || '小可爱'
        },
        greetingText() {
            const hour = new Date().getHours()
            if (hour < 6) return '夜深了'
            if (hour < 11) return '早上好'
            if (hour < 14) return '中午好'
            if (hour < 18) return '下午好'
            return '晚上好'
        },
        todayDate() {
            const now = new Date()
            const weekDays = ['日', '一', '二', '三', '四', '五', '六']
            return `${now.getMonth() + 1}月${now.getDate()}日 星期${weekDays[now.getDay()]}`
        },
        hasReminders() {
            if (!this.reminderData) return false
            return (this.reminderCommemorationDays || []).length > 0
                || (this.reminderCards || []).length > 0
                || (this.reminderMenstruation && this.reminderMenstruation.length > 0)
                || this.todayTimeline.length > 0
        },
        todayTimeline() {
            return (this.reminderData && this.reminderData.timeline && this.reminderData.timeline.todayEvents) || []
        },
        reminderCommemorationDays() {
            if (!this.reminderData || !this.reminderData.commemorationDays) return []
            const data = this.reminderData.commemorationDays
            if (data && Array.isArray(data.upcoming)) return data.upcoming
            return Array.isArray(data) ? data : []
        },
        reminderCards() {
            if (!this.reminderData || !this.reminderData.loversCards) return []
            const data = this.reminderData.loversCards
            if (data && Array.isArray(data.cards)) return data.cards
            return Array.isArray(data) ? data : []
        },
        reminderMenstruation() {
            if (!this.reminderData || !this.reminderData.menstruation) return null
            const data = this.reminderData.menstruation
            if (data && Array.isArray(data.records)) return data.records
            if (Array.isArray(data)) return data
            return null
        }
    },
    watch: {
        mobileSections: {
            immediate: true,
            handler(list) {
                if (!list.length) return
                if (!list.some(item => item.key === this.activeMobileSection)) {
                    this.activeMobileSection = list[0].key
                } else if (!this.userSelectedMobileSection && list[0].key === 'notice') {
                    this.activeMobileSection = 'notice'
                }
            }
        }
    },
    mounted() {
        this.handleResize()
        window.addEventListener('resize', this.handleResize)
        document.addEventListener('click', this.handleDocumentClick)
        document.addEventListener('keydown', this.handleDocumentKeydown)
        this.getNoticeList()
        this.refreshUnreadCount()
        this.refreshCenterAllowed()
        this.centerTimer = setInterval(() => this.refreshCenterAllowed(), 30000)
    },
    async activated() {
        this.handleResize()
        const state = this.readHomeReturn()
        if (state?.account === String(this.$store.getters.id)) {
            this.pendingHomeReturn = state
            this.viewMode = state.viewMode
            this.activeMobileSection = state.section
            this.userSelectedMobileSection = true
            this.centerReturnState = state.center
        }
        this.homeDataReady = false
        this.refreshUnreadCount()
        await this.$nextTick()
        const shopping = this.$refs.homeShopping
        if (shopping && this.pendingHomeReturn?.shoppingFilter != null) {
            shopping.selected = this.pendingHomeReturn.shoppingFilter
        }
        await Promise.all([this.getBillList(), this.getTodayReminderData(), shopping?.reload()])
        this.homeDataReady = true
        this.restoreHomePosition()
    },
    deactivated() {
        this.pendingHomeReturn = null
    },
    beforeUnmount() {
        clearInterval(this.centerTimer)
        window.removeEventListener('resize', this.handleResize)
        document.removeEventListener('click', this.handleDocumentClick)
        document.removeEventListener('keydown', this.handleDocumentKeydown)
    },
    methods: {
        iconUrl,
        readHomeReturn() {
            const { mobileHome, workbench } = history.state || {}
            const account = String(this.$store.getters.id)
            if (mobileHome?.account === account) return mobileHome
            if (workbench?.account !== account) return null
            const sections = { pending: 'todo', bill: 'bill', calendar: 'reminder', reminder: 'reminder', shopping: 'shopping' }
            const targetSection = sections[workbench.card || workbench.section]
            const center = workbench.centerState
            return {
                account,
                viewMode: workbench.viewMode,
                section: targetSection || this.activeMobileSection,
                card: workbench.card === 'center' ? 'center' : targetSection,
                shoppingFilter: workbench.shoppingFilter || '__all__',
                center: center && { ...center, groupId: center.space === 'personal' ? null : center.space }
            }
        },
        startCardTouch(event) {
            const scroller = event.target.closest('[data-home-scroll]')
            this.cardTouchStartedScrolled = !!scroller?.scrollTop
        },
        keepCardTouch(event) {
            if (this.cardTouchStartedScrolled) event.stopPropagation()
        },
        rememberHomeTrigger(event) {
            if (event.button || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return
            const trigger = event.target.closest('[data-home-trigger]')
            if (!trigger || trigger === this.$refs.quickTrigger) return
            const card = trigger.closest('[data-m-section]')?.dataset.mSection || null
            this.saveHomeReturn(trigger.dataset.homeTrigger, card)
        },
        rememberCenterMenu() {
            this.saveHomeReturn('center-entries', 'center')
        },
        saveHomeReturn(trigger, card) {
            const scroll = card && this.$refs.homePage.querySelector(`[data-home-scroll="${card}"]`)?.scrollTop
            history.replaceState({
                ...history.state,
                workbench: null,
                mobileHome: {
                    account: String(this.$store.getters.id),
                    viewMode: this.viewMode,
                    section: card && card !== 'center' ? card : this.activeMobileSection,
                    wide: this.isWideHome,
                    shoppingFilter: this.$refs.homeShopping?.selected,
                    center: this.$refs.actionCenter?.getReturnSnapshot(),
                    card, trigger, scroll
                }
            }, '')
        },
        async restoreHomePosition() {
            const state = this.pendingHomeReturn
            if (!state || !this.homeDataReady || this.$route.path !== '/m/home') return
            if (state.viewMode === 'center' && (!this.centerChecked ||
                (this.centerActive && !this.$refs.actionCenter?.hasSettled))) return
            await this.$nextTick()
            if (this.pendingHomeReturn !== state || this.$route.path !== '/m/home') return
            const root = this.$refs.homePage
            const card = state.card && root.querySelector(`[data-m-section="${state.card}"]`)
            const scroller = card?.querySelector(`[data-home-scroll="${state.card}"]`)
            if (scroller) scroller.scrollTop = state.scroll || 0
            const trigger = !state.wide && this.isWideHome && state.card !== 'center' ? null :
                [...root.querySelectorAll('[data-home-trigger]')].find(el =>
                    el.dataset.homeTrigger === state.trigger && el.getClientRects().length)
            const heading = card?.querySelector('[data-home-heading]')
            const fallback = heading?.getClientRects().length ? heading : root.querySelector('.home-hero__row')
            const focusTarget = trigger || fallback
            focusTarget?.focus({ preventScroll: true })
            this.pendingHomeReturn = null
        },
        handleResize() {
            this.viewportWidth = window.innerWidth
        },
        toggleQuickMenu() {
            this.quickMenuOpen = !this.quickMenuOpen
            if (this.quickMenuOpen) {
                this.$nextTick(() => {
                    this.$refs.quickMenu?.querySelector('[role="menuitem"]')?.focus({ preventScroll: true })
                })
            }
        },
        closeQuickMenu(restoreFocus = false) {
            const wasOpen = this.quickMenuOpen
            this.quickMenuOpen = false
            if (restoreFocus && wasOpen) {
                this.$refs.quickTrigger?.focus({ preventScroll: true })
            }
        },
        handleDocumentClick(event) {
            if (this.quickMenuOpen && !this.$refs.quickWrap?.contains(event.target)) {
                this.quickMenuOpen = false
            }
        },
        handleDocumentKeydown(event) {
            if (event.key === 'Escape' && this.quickMenuOpen) {
                event.preventDefault()
                this.closeQuickMenu(true)
            }
        },
        onQuickMenuKeydown(event) {
            if (event.key === 'Escape') {
                event.preventDefault()
                this.closeQuickMenu(true)
                return
            }
            const items = [...(this.$refs.quickMenu?.querySelectorAll('[role="menuitem"]') || [])]
            if (!items.length) return
            const idx = items.indexOf(document.activeElement)
            if (event.key === 'ArrowDown') {
                event.preventDefault()
                items[(idx + 1) % items.length]?.focus({ preventScroll: true })
            } else if (event.key === 'ArrowUp') {
                event.preventDefault()
                items[(idx - 1 + items.length) % items.length]?.focus({ preventScroll: true })
            }
        },
        go(path) {
            if (path && this.$router.resolve(path).matched.length > 0) {
                this.$router.push(path)
            } else {
                showToast('功能即将上线')
            }
        },
        toggleHomeView() {
            this.viewMode = this.viewMode === 'center' ? 'classic' : 'center'
            localStorage.setItem('pnkx-home-view', this.viewMode)
        },
        async refreshCenterAllowed() {
            try {
                const capabilities = await getFeatureCapabilities()
                this.centerAllowed = !!capabilities.actionCenterV2 && !this.centerDenied
            } catch (e) {
                this.centerAllowed = false
            } finally {
                this.centerChecked = true
                this.restoreHomePosition()
            }
        },
        onCenterForbidden() {
            this.centerDenied = true
            this.centerAllowed = false
            this.restoreHomePosition()
        },
        refreshAll() {
            if (this.$refs.homeShopping) this.$refs.homeShopping.reload()
            if (this.centerActive && this.$refs.actionCenter) this.$refs.actionCenter.load()
            this.getNoticeList()
            this.getTodayReminderData()
            this.getBillList()
            this.refreshUnreadCount()
            setTimeout(() => {
                this.refreshing = false
            }, 500)
        },
        navigateToMenstruation() { this.go('/m/menstruation') },
        navigateToCommemoration() { this.go('/m/commemoration-day') },
        navigateToCard() { this.go('/m/card') },
        navigateToReminder() { this.go('/m/reminder') },
        navigateToCalendar() { this.go('/m/calendar') },
        navigateToBookkeeping() { this.go('/m/bookkeeping') },
        navigateToSearch() { this.go('/m/search') },
        timelineType(type) {
            const labels = {
                todo: '待办',
                commemoration: '纪念日',
                menstruation: '经期',
                bookkeeping: '记账',
                meal_plan: '餐饮计划',
                shopping_plan: '购物计划',
                reading_goal: '阅读目标',
                life_report: '生活报告'
            }
            return labels[type] || '生活事项'
        },
        navigateTimeline(item) {
            if (!item.appRoute) return
            this.go(uniappPathToMobile(item.appRoute))
        },
        refreshUnreadCount() {
            countUnread().then(res => {
                this.unreadCount = res.data || 0
            }).catch(() => {})
        },
        handleClickToDoList() {
            this.go('/m/todo')
        },
        openTodo(todo) {
            const canEdit = hasWorkbenchPermission(this.$store.getters.permissions, 'px:life:todo:edit')
            this.go(canEdit && todo.id != null ? '/m/todo/edit?id=' + encodeURIComponent(todo.id) : '/m/todo')
        },
        handleFabAction(action) {
            this.quickMenuOpen = false
            this.go(action.path)
        },
        getNoticeList() {
            const regex = /(<([^>]+)>)/ig
            const imgSrcRegex = /<img[^>]*\ssrc=["']([^"']+)["']/i
            listNotice().then(response => {
                const rows = response.rows || []
                rows.forEach(item => {
                    if (item.firstPicture) {
                        const matched = item.firstPicture.match(imgSrcRegex)
                        item.firstPicture = matched ? matched[1] : ''
                    }
                    item.noticeContent = String(item.noticeContent || '').replace(regex, '')
                })
                this.noticeList = rows
                localStorage.setItem('homepageNoticeList', JSON.stringify(rows))
            }).catch(() => {})
        },
        noticeImage(src) {
            if (!src) return ''
            if (/^https?:\/\//.test(src)) return src
            const base = import.meta.env.VUE_APP_BASE_API || ''
            return src.indexOf('/') === 0 ? base + src : src
        },
        onNoticeChange(index) {
            this.current = index
        },
        handleOpenNotice(item) {
            showDialog({
                title: item.noticeTitle || '通知公告',
                message: item.noticeContent || '暂无内容',
                confirmButtonText: '知道了'
            })
        },
        commemorationDesc(item) {
            return item.repeat
                ? `每年${this.$parseTime(item.date, '{m}月{d}日')}`
                : this.$parseTime(item.date, '{y}年{m}月{d}日')
        },
        getTodayReminderData() {
            return getTodayReminders().then(res => {
                this.reminderData = res.data || null
                if (!this.reminderData) return
                const setting = this.reminderData.menstruationAssistantSetting
                if (setting) {
                    this.menstruationAssistantSetting = {
                        state: setting.state || '',
                        cycle: setting.cycle,
                        duration: setting.duration
                    }
                }
                this.computeMenstruation()
                this.computePregnancy()
                this.toDoList = (this.reminderData.todo || []).map(item => ({
                    ...item, remark: item.remark ? String(item.remark).replace(/<[^>]*>/g, '') : item.remark
                }))
            }).catch(() => {})
        },
        computeMenstruation() {
            const records = this.reminderMenstruation
            if (!records || records.length === 0) return
            const prefix = '您的小可爱'
            const labelPrefix = '请提醒您的小可爱'
            if (records[0].type === '0') {
                let diff = this.$getTimeDifference(String(records[0].date), this.nowTime)
                const day = Number(diff.slice(0, diff.indexOf('天')))
                this.menstruation =
                    `${prefix}大姨妈已经<span style="color: var(--pnkx-primary); font-weight: bold;"> ${day + 1} </span>天`
                this.menstruationLabel = `${labelPrefix}不要吃冰的、辣的，注意保暖、少生气！！！`
            } else if (records[0].type === '1' && records[1]) {
                let diff = this.$getTimeDifference(this.nowTime, String(records[1].date))
                const day = Number(diff.slice(0, diff.indexOf('天')))
                const cycle = Number(this.menstruationAssistantSetting.cycle)
                if (Number(day) + cycle > 5 && Number(day) + cycle <= cycle) return
                if (Number(day) + cycle < 0) {
                    this.menstruation =
                        `${prefix}大姨妈已经推迟<span style="color: var(--pnkx-danger); font-weight: bold; font-size: 1.2em;"> ${(Number(day) + cycle) * -1} </span>天`
                    this.menstruationLabel = `${labelPrefix}不要着急，大不了养个娃！！！`
                    return
                }
                this.menstruation =
                    `${prefix}大姨妈还有<span style="color: var(--pnkx-primary); font-weight: bold;"> ${Number(day) + cycle + 1} </span>天`
                this.menstruationLabel = `${labelPrefix}提前准备好姨妈巾！！！`
            }
        },
        computePregnancy() {
            const menstruation = this.reminderData.menstruation
            if (!menstruation || !menstruation.lastStartDate) return
            const day = menstruation.daysSinceLastStart || 0
            this.pregnancy = [Math.floor(day / 7), day % 7, day + '天']
        },
        getBillList() {
            return listRecord({ version: 1 }).then(res => {
                const rows = res.rows || []
                const billMap = new Map()
                rows.forEach(item => {
                    const dateKey = this.$parseTime(item.payTime, '{y}-{m}-{d}')
                    let group = billMap.get(dateKey)
                    if (!group) {
                        group = { payTime: dateKey, recordList: [] }
                        billMap.set(dateKey, group)
                    }
                    group.recordList.push(item)
                })
                this.billList = Array.from(billMap.values())
            }).catch(() => {})
        }
    }
}
</script>

<style lang="scss" scoped>
.home-page {
    flex: 1 1 0;
    height: 100%;
    min-height: 0;
    padding: 12px;
    gap: 12px;
    display: flex;
    flex-direction: column;
    overflow: hidden;
    box-sizing: border-box;
    background: var(--pnkx-bg);

    :focus-visible {
        outline: 2px solid var(--pnkx-primary);
        outline-offset: -2px;
    }
}

.home-sr-only {
    position: absolute;
    width: 1px;
    height: 1px;
    overflow: hidden;
    clip-path: inset(50%);
}

/* 问候头部：72px 固定高度预算 */
.home-hero {
    flex: none;
    height: 72px;
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 8px;
    padding: 8px 12px;
    border: 1px solid var(--pnkx-border-soft);
    border-radius: 12px;
    background: var(--pnkx-surface);
    box-sizing: border-box;

    &__text {
        flex: 1;
        min-width: 0;
    }

    &__row {
        font-size: 17px;
        font-weight: 700;
        color: var(--pnkx-text);
        line-height: 1.25;
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
    }

    &__date {
        margin-top: 3px;
        font-size: 12px;
        color: var(--pnkx-text-secondary);
        white-space: nowrap;
        overflow: hidden;
        text-overflow: ellipsis;
    }

    &__actions {
        display: flex;
        align-items: center;
        gap: 6px;
        flex-shrink: 0;
    }

    &__chip {
        padding: 0 10px;
        min-height: 44px;
        font-size: 12px;
        font-weight: 600;
        color: var(--pnkx-primary);
        white-space: nowrap;
        border-radius: 999px;
        border: 1px solid var(--pnkx-border);
        background: var(--pnkx-primary-soft);
        cursor: pointer;

        &:active { opacity: 0.8; }
    }

    &__btn {
        position: relative;
        width: 44px;
        height: 44px;
        border-radius: 50%;
        border: 1px solid var(--pnkx-border);
        background: var(--pnkx-surface-muted);
        color: var(--pnkx-text);
        font-size: 17px;
        display: flex;
        align-items: center;
        justify-content: center;
        cursor: pointer;

        &:active { opacity: 0.8; }

        .van-icon { color: var(--pnkx-text-secondary); }

        &--primary {
            background: var(--pnkx-primary);
            border-color: var(--pnkx-primary);
            color: var(--pnkx-text-inverse);
            font-size: 20px;
            font-weight: 600;
        }
    }

    &__bell-icon {
        width: 17px;
        height: 17px;
        object-fit: contain;
    }

    &__badge {
        position: absolute;
        top: -3px;
        right: -3px;
        min-width: 16px;
        height: 16px;
        line-height: 16px;
        padding: 0 4px;
        border-radius: 8px;
        background: var(--pnkx-danger);
        color: #fff;
        font-size: 10px;
        text-align: center;
    }
}

/* 头部快捷菜单（替代浮动 FAB） */
.home-quick-wrap {
    position: relative;
}

.home-quick-menu {
    position: absolute;
    top: calc(100% + 6px);
    right: 0;
    z-index: 90;
    min-width: 156px;
    padding: 6px;
    border: 1px solid var(--pnkx-border);
    border-radius: 12px;
    background: var(--pnkx-surface);
    box-shadow: var(--pnkx-shadow-3, 0 8px 24px rgba(15, 23, 42, 0.16));
    display: flex;
    flex-direction: column;
    gap: 2px;

    &__item {
        display: flex;
        align-items: center;
        gap: 8px;
        width: 100%;
        min-height: 40px;
        padding: 6px 10px;
        border: 0;
        border-radius: 8px;
        background: transparent;
        color: var(--pnkx-text);
        font-size: 13px;
        font-weight: 600;
        text-align: left;
        cursor: pointer;
        white-space: nowrap;

        &:hover,
        &:focus-visible {
            background: var(--pnkx-surface-muted);
            color: var(--pnkx-primary);
        }

        &--accent {
            color: var(--pnkx-primary);
        }
    }

    &__icon {
        width: 24px;
        height: 24px;
        border-radius: 6px;
        background: var(--pnkx-primary-soft);
        display: inline-flex;
        align-items: center;
        justify-content: center;
        flex: none;

        img {
            width: 15px;
            height: 15px;
            object-fit: contain;
        }
    }

    &__ai {
        color: var(--pnkx-primary);
        font-size: 11px;
        font-weight: 700;
    }

    &__divider {
        height: 1px;
        margin: 4px 6px;
        background: var(--pnkx-border-soft);
    }
}

/* 窄屏（<600px）分区选择器 */
.home-section-bar {
    flex: none;
    height: 44px;
    display: flex;
    align-items: center;
}

.home-section-select {
    width: 100%;
    height: 44px;
    padding: 0 12px;
    border: 1px solid var(--pnkx-border);
    border-radius: 10px;
    background: var(--pnkx-surface);
    color: var(--pnkx-text);
    font-size: 14px;
    font-weight: 600;
}

/* Pull-refresh + Stage: 严格定高，外层零滚动 */
.home-pull {
    flex: 1 1 0;
    min-height: 0;
    height: 100%;
    overflow: hidden;
    display: flex;
    flex-direction: column;

    ::v-deep(.van-pull-refresh__track) {
        flex: 1 1 0;
        min-height: 0;
        height: 100%;
        display: flex;
        flex-direction: column;
    }
}

.home-stage {
    flex: 1 1 0;
    min-height: 0;
    height: 100%;
    display: flex;
    flex-direction: column;
    overflow: hidden;
}

/* 原版视图卡区：768px 预算 696px（公告 132px + 12px + 双列 552px / 每卡 270px） */
.home-body {
    flex: 1 1 0;
    min-height: 0;
    height: 100%;
    display: grid;
    grid-template-rows: minmax(0, 1fr);
    gap: 12px;
    overflow: hidden;

    &--with-notice {
        grid-template-rows: 132px minmax(0, 1fr);
    }

    &--single {
        display: flex;
        flex-direction: column;
    }
}

.home-columns {
    min-height: 0;
    height: 100%;
    display: grid;
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 12px;
    overflow: hidden;

    &--single {
        flex: 1 1 0;
        display: flex;
        flex-direction: column;
    }
}

.home-col {
    min-height: 0;
    height: 100%;
    display: grid;
    grid-template-rows: repeat(2, minmax(0, 1fr));
    gap: 12px;
    overflow: hidden;

    &--single-card {
        grid-template-rows: minmax(0, 1fr);
    }
}

.home-columns--single .home-col {
    flex: 1 1 0;
    display: flex;
    flex-direction: column;
}

.home-shopping-slot {
    min-height: 0;
    height: 100%;
    display: flex;
    flex-direction: column;
    overflow: hidden;
}

/* 通用三段卡片结构（卡头 / 卡内滚动 / 卡底） */
.home-card {
    height: 100%;
    min-height: 0;
    margin-bottom: 0;
    padding: 10px 12px;
    display: flex;
    flex-direction: column;
    overflow: hidden;
    box-sizing: border-box;

    &__scroll {
        flex: 1 1 0;
        min-height: 0;
        overflow-y: auto;
        overflow-x: hidden;
        overscroll-behavior: contain;
    }

    &__empty {
        padding: 18px 0;
        text-align: center;
        font-size: 12px;
        color: var(--pnkx-text-muted);
    }

    &__footer {
        flex: none;
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 8px;
        min-height: 38px;
        padding-top: 4px;
        margin-top: 4px;
        border-top: 1px solid var(--pnkx-border-soft);
    }

    &__link {
        background: transparent;
        border: 0;
        padding: 4px 0;
        min-height: 36px;
        color: var(--pnkx-primary);
        font-size: 12px;
        font-weight: 600;
        cursor: pointer;
    }
}

/* 卡片头 */
.home-head {
    flex: none;
    display: flex;
    align-items: center;
    min-height: 32px;
    margin-bottom: 6px;

    &__icon {
        width: 24px;
        height: 24px;
        border-radius: 7px;
        display: flex;
        align-items: center;
        justify-content: center;
        margin-right: 8px;
        flex-shrink: 0;

        img {
            width: 15px;
            height: 15px;
            object-fit: contain;
        }

        &--notice { background: var(--pnkx-warning-soft); }
        &--reminder { background: var(--pnkx-primary-soft); }
        &--bill { background: var(--pnkx-warning-soft); }
        &--todo { background: var(--pnkx-success-soft); }
    }

    &__title {
        font-size: 14px;
        font-weight: 600;
        color: var(--pnkx-text);
        flex: 1;
    }
}

/* 通知公告轮播（宽屏 132px / 窄屏全高） */
.home-notice {
    height: 100%;
    min-height: 0;
    margin-bottom: 0;
    padding: 10px 12px;
    display: flex;
    flex-direction: column;
    overflow: hidden;
    box-sizing: border-box;

    &__body {
        flex: 1 1 0;
        min-height: 0;
        overflow: hidden;
    }

    &__swipe {
        height: 100%;
        min-height: 74px;
    }

    &__card {
        display: flex;
        align-items: center;
        background: var(--pnkx-surface-muted);
        border-radius: 10px;
        padding: 8px;
        height: 100%;
        max-height: 140px;
        box-sizing: border-box;
        cursor: pointer;
    }

    &__img {
        width: 58px;
        height: 58px;
        border-radius: 8px;
        overflow: hidden;
        flex-shrink: 0;

        img {
            width: 100%;
            height: 100%;
            object-fit: cover;
        }

        &--placeholder {
            background: var(--pnkx-primary-soft);
            display: flex;
            align-items: center;
            justify-content: center;
            font-size: 12px;
            font-weight: 700;
            color: var(--pnkx-primary);
            text-align: center;
            padding: 4px;
            box-sizing: border-box;
        }
    }

    &__info {
        flex: 1;
        margin-left: 10px;
        min-width: 0;
        display: flex;
        flex-direction: column;
        justify-content: center;
    }

    &__top {
        display: flex;
        align-items: center;
        margin-bottom: 3px;
    }

    &__tag {
        background: var(--pnkx-primary-soft);
        color: var(--pnkx-primary);
        font-size: 10px;
        padding: 1px 6px;
        border-radius: 999px;
        white-space: nowrap;
        margin-right: 6px;
        flex-shrink: 0;
    }

    &__title {
        font-size: 13px;
        color: var(--pnkx-text);
        font-weight: 600;
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
        flex: 1;
    }

    &__content {
        font-size: 12px;
        color: var(--pnkx-text-muted);
        line-height: 1.45;
        display: -webkit-box;
        -webkit-box-orient: vertical;
        -webkit-line-clamp: 2;
        overflow: hidden;
    }

    &__dots {
        display: flex;
        align-items: center;
        gap: 4px;
    }

    &__dot {
        width: 6px;
        height: 6px;
        border-radius: 3px;
        background: var(--pnkx-border);
        transition: all 0.3s ease;

        &--active {
            width: 14px;
            background: var(--pnkx-primary);
        }
    }
}

/* 今日提醒 */
.home-reminder {
    &__group {
        border-top: 1px solid var(--pnkx-border-soft);
        padding-top: 4px;
        margin-top: 4px;

        &:first-of-type {
            border-top: none;
            padding-top: 0;
            margin-top: 0;
        }
    }

    &__item {
        display: flex;
        align-items: center;
        padding: 7px 0;
        cursor: pointer;

        &:active { opacity: 0.7; }
    }

    &__icon {
        width: 28px;
        height: 28px;
        border-radius: 8px;
        display: flex;
        align-items: center;
        justify-content: center;
        margin-right: 8px;
        flex-shrink: 0;
        font-size: 14px;

        img {
            width: 16px;
            height: 16px;
            object-fit: contain;
        }

        &--commemoration { background: var(--pnkx-primary-soft); }
        &--card { background: var(--pnkx-danger-soft); }
        &--menstruation { background: var(--pnkx-danger-soft); }
        &--timeline { background: var(--pnkx-info-soft); }
    }

    &__content {
        flex: 1;
        min-width: 0;
    }

    &__title {
        font-size: 13px;
        color: var(--pnkx-text);
        font-weight: 500;
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
    }

    &__desc {
        font-size: 11px;
        color: var(--pnkx-text-muted);
        margin-top: 2px;
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
    }

    &__action {
        display: flex;
        align-items: center;
        flex-shrink: 0;
        margin-left: 8px;
    }

    &__days {
        font-size: 13px;
        font-weight: 700;
        color: var(--pnkx-primary);
        margin-right: 4px;
    }

    &__status {
        font-size: 10px;
        padding: 1px 6px;
        border-radius: 999px;
        margin-right: 4px;

        &--pending { color: var(--pnkx-danger); background: var(--pnkx-danger-soft); }
        &--scoring { color: var(--pnkx-primary); background: var(--pnkx-primary-soft); }
    }

    &__arrow {
        font-size: 12px;
        color: var(--pnkx-text-muted);
    }
}

/* 今日账单 */
.home-bill {
    padding: 10px 0 8px;

    .home-head,
    .home-card__footer {
        padding-left: 12px;
        padding-right: 12px;
    }
}

/* 今日待办 */
.home-todo {
    &__count {
        font-size: 11px;
        color: #fff;
        background: var(--pnkx-success);
        border-radius: 999px;
        padding: 1px 8px;
    }

    &__item {
        display: flex;
        align-items: flex-start;
        padding: 7px 0;
        border-bottom: 1px solid var(--pnkx-border-soft);
        cursor: pointer;

        &:last-child {
            border-bottom: none;
            padding-bottom: 0;
        }
    }

    &__checkbox {
        flex-shrink: 0;
        margin-right: 8px;
        margin-top: 2px;
    }

    &__circle {
        width: 16px;
        height: 16px;
        border-radius: 50%;
        border: 1px solid var(--pnkx-success);
        background: var(--pnkx-success-soft);
        box-sizing: border-box;
        display: block;
    }

    &__content {
        flex: 1;
        min-width: 0;
    }

    &__title {
        font-size: 13px;
        color: var(--pnkx-text);
        font-weight: 500;
        line-height: 1.35;
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
    }

    &__note {
        font-size: 11px;
        color: var(--pnkx-text-muted);
        margin-top: 2px;
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
    }
}
</style>
