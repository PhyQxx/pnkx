<template>
    <div ref="root" class="action-center m-card" data-m-section="center">
        <!-- Fixed Header: Title + Space + Common Entries / Manage + Refresh -->
        <div class="ac-head">
            <div class="ac-head__left">
                <div class="ac-head__title">今天要处理</div>
                <div class="ac-head__date">{{ todayLabel }}</div>
            </div>
            <div class="ac-head__controls">
                <button type="button" class="ac-pill-btn" @click="spaceVisible = true">
                    {{ spaceLabels[spaceIndex] }} ▾
                </button>
                <button type="button" class="ac-pill-btn" data-home-trigger="center-entries" @click="entriesSheetVisible = true">
                    常用入口
                </button>
                <button type="button" class="ac-pill-btn" :disabled="loading" @click="load">
                    刷新
                </button>
            </div>
        </div>

        <!-- Section Switcher: Wide visible tabs / Narrow selector -->
        <div class="ac-section-bar">
            <div v-if="!isNarrow" class="ac-section-tabs" role="tablist" aria-label="行动中心分区">
                <button
                    v-for="tab in sectionTabs"
                    :key="tab.key"
                    type="button"
                    role="tab"
                    :aria-selected="activeSection === tab.key"
                    :data-ac-section="tab.key"
                    class="ac-section-tab"
                    :class="{ 'is-active': activeSection === tab.key, 'is-urgent': tab.key === 'urgent' && tab.count > 0 }"
                    @click="selectSection(tab.key)"
                >
                    <span>{{ tab.label }}</span>
                    <span class="ac-count" :class="{ 'ac-count--danger': tab.key === 'urgent' && tab.count > 0 }">{{ tab.count }}</span>
                </button>
            </div>
            <select v-else v-model="activeSection" aria-label="行动中心分区" class="ac-section-select" @change="userSelectedSection = true">
                <option v-for="tab in sectionTabs" :key="tab.key" :value="tab.key">
                    {{ tab.label }}（{{ tab.count }}）
                </option>
            </select>
        </div>

        <div v-if="error" class="ac-note ac-note--error">{{ error }}</div>

        <!-- Single Main Action Card -->
        <div class="ac-panel">
            <div class="ac-panel__head" tabindex="-1" data-home-heading>
                <span class="ac-dot" :class="'ac-dot--' + currentTab.tone"></span>
                <span class="ac-panel__title">{{ currentTab.label }}</span>
                <span class="ac-count" :class="{ 'ac-count--danger': currentTab.key === 'urgent' && currentTab.count > 0 }">{{ currentTab.count }}</span>
            </div>

            <div ref="scrollEl" class="ac-panel__body" data-home-scroll="center">
                <div v-if="loading && !hasLoadedOnce" class="ac-note">正在加载当前空间…</div>

                <!-- 必须处理 -->
                <template v-else-if="activeSection === 'urgent'">
                    <template v-if="overdueTodos.length || (data.generationFailures || []).length">
                        <div v-for="(todo, index) in overdueTodos" :key="'overdue-' + todo.id" class="ac-item ac-item--overdue" :style="{ '--i': index }">
                            <div class="ac-item__main">
                                <div class="ac-item__title">{{ todo.content }}</div>
                                <div class="ac-item__meta">
                                    <span class="ac-chip ac-chip--plain">{{ shortTime(todo.planEndTime) }}</span>
                                    <span class="ac-tag ac-tag--danger">已逾期</span>
                                </div>
                            </div>
                            <van-button
                                v-if="data.canEdit"
                                size="small"
                                type="danger"
                                :disabled="loading || busyItems['todo:' + todo.id]"
                                @click="complete(todo)"
                            >完成</van-button>
                        </div>
                        <feature-gate feature="chargeInstanceV2">
                            <div
                                v-for="(failure, index) in data.generationFailures || []"
                                :key="'failure-' + failure.id"
                                class="ac-item ac-item--warning"
                                :style="{ '--i': overdueTodos.length + index }"
                            >
                                <div class="ac-item__main">
                                    <div class="ac-item__title">{{ failure.source_name }} · {{ failure.due_date }}</div>
                                    <div class="ac-item__meta">
                                        <span class="ac-chip ac-chip--plain">已尝试 {{ failure.attempt_count }} 次</span>
                                        <span class="ac-chip ac-chip--plain">下次不早于 {{ shortTime(failure.next_retry_at) || '下一轮调度' }}</span>
                                    </div>
                                </div>
                                <div class="ac-item__actions">
                                    <van-button size="small" type="primary" :disabled="busyItems['charge:' + failure.id]" @click="retryCharge(failure, 'retry')">重试</van-button>
                                    <van-button size="small" plain :disabled="busyItems['charge:' + failure.id]" @click="retryCharge(failure, 'dismiss')">忽略</van-button>
                                </div>
                            </div>
                        </feature-gate>
                    </template>
                    <div v-else class="ac-empty">当前暂无必须处理事项</div>
                </template>

                <!-- 到期待办 -->
                <template v-else-if="activeSection === 'todo'">
                    <div
                        v-for="(todo, index) in expanded ? upcomingTodos : upcomingTodos.slice(0, 5)"
                        :key="todo.id"
                        class="ac-item"
                        :style="{ '--i': index }"
                    >
                        <div class="ac-item__main">
                            <div class="ac-item__title">{{ todo.content }}</div>
                            <div class="ac-item__meta">
                                <span class="ac-chip ac-chip--plain">{{ shortTime(todo.planEndTime) }}</span>
                            </div>
                        </div>
                        <van-button
                            v-if="data.canEdit"
                            size="small"
                            type="primary"
                            :disabled="loading || busyItems['todo:' + todo.id]"
                            @click="complete(todo)"
                        >完成</van-button>
                    </div>
                    <div v-if="!loading && !upcomingTodos.length" class="ac-empty">暂无到期待办</div>
                </template>

                <!-- 今日餐饮 -->
                <template v-else-if="activeSection === 'meal'">
                    <div v-for="meal in data.meals || []" :key="'meal-' + meal.id" class="ac-item" role="link" tabindex="0"
                        :data-home-trigger="'center-meal-' + meal.id" @click="go('meal')"
                        @keydown.enter.prevent="$event.currentTarget.click()">
                        <div class="ac-item__main">
                            <div class="ac-item__title">{{ meal.title }}</div>
                            <div class="ac-item__meta"><span class="ac-chip ac-chip--plain">{{ meal.servings }} 份</span></div>
                        </div>
                        <span class="ac-link">查看计划</span>
                    </div>
                    <div v-if="!loading && !(data.meals || []).length" class="ac-empty">今天暂无餐饮计划</div>
                </template>

                <!-- 纪念日准备 -->
                <template v-else-if="activeSection === 'commemoration'">
                    <commemoration-preparations
                        v-if="(data.commemorations || []).length"
                        :items="data.commemorations"
                        :can-edit="data.canEdit"
                        @changed="load"
                    />
                    <div v-else class="ac-empty">未来 30 天暂无纪念日准备</div>
                </template>

                <!-- 提醒事项 -->
                <template v-else-if="activeSection === 'reminder'">
                    <feature-gate feature="reminderEventV2">
                        <div v-for="event in visibleEvents" :key="'event-' + event.id" class="ac-item">
                            <div class="ac-item__main">
                                <div class="ac-item__title">{{ event.title }}</div>
                                <div class="ac-item__meta">
                                    <span class="ac-tag" :class="event.state === 'open' ? 'ac-tag--primary' : 'ac-tag--plain'">
                                        {{ states[event.state] || event.state }}
                                    </span>
                                    <span class="ac-chip ac-chip--plain">{{ event.readAt ? '已读' : '未读' }}</span>
                                </div>
                            </div>
                            <div class="ac-item__actions">
                                <van-button v-if="!event.readAt" size="small" plain :disabled="busyItems['reminder:' + event.id]" @click="act(event, 'read')">已读</van-button>
                                <van-button size="small" type="primary" :disabled="busyItems['reminder:' + event.id]" @click="act(event, 'snooze')">一小时后</van-button>
                                <van-button size="small" plain :disabled="busyItems['reminder:' + event.id]" @click="act(event, 'dismiss')">忽略本次</van-button>
                            </div>
                        </div>
                        <div v-if="!loading && !visibleEvents.length" class="ac-empty">当前暂无待处理提醒</div>
                    </feature-gate>
                </template>
            </div>

            <!-- Panel Footer -->
            <div class="ac-panel__footer">
                <template v-if="activeSection === 'todo' && data.todoCount > 5">
                    <button type="button" class="ac-footer-btn" @click="expanded = !expanded">
                        {{ expanded ? '收起' : `查看全部（${data.todoCount}）` }}
                    </button>
                    <div v-if="expanded && data.todoCount > 20" class="ac-pager">
                        <van-button size="mini" plain :disabled="page === 1" @click="turn(-1)">上一页</van-button>
                        <span class="ac-pager__num">{{ page }}</span>
                        <van-button size="mini" plain :disabled="page * 20 >= data.todoCount" @click="turn(1)">下一页</van-button>
                    </div>
                </template>
                <button v-else-if="activeSection === 'todo'" type="button" class="ac-footer-btn" data-home-trigger="center-todo" @click="go('todo')">查看待办 ›</button>
                <button v-else-if="activeSection === 'meal'" type="button" class="ac-footer-btn" data-home-trigger="center-meal" @click="go('meal')">查看餐饮计划 ›</button>
                <button v-else-if="spaceIndex === 0" type="button" class="ac-footer-btn" data-home-trigger="center-bill" @click="go('bookkeeping')">查看账本 ›</button>
            </div>
        </div>

        <!-- 空间选择弹层 -->
        <van-popup v-model:show="spaceVisible" position="bottom" round teleport="body">
            <van-picker
                :columns="spaceLabels"
                :model-value="[spaceLabels[spaceIndex]]"
                title="切换空间"
                @confirm="onSpaceConfirm"
                @cancel="spaceVisible = false"
            />
        </van-popup>

        <!-- 常用入口与管理入口原生弹层（内部可滚动） -->
        <van-popup v-model:show="entriesSheetVisible" position="bottom" round teleport="body">
            <div class="ac-sheet">
                <div class="ac-sheet__head">
                    <span>{{ editing ? '管理常用入口' : '常用入口' }}</span>
                    <button v-if="!editing" type="button" class="ac-sheet__action" :disabled="!preferencesReady || savingPins" @click="openEditPins">管理入口</button>
                    <button v-else type="button" class="ac-sheet__action" :disabled="savingPins" @click="editing = false">返回</button>
                </div>
                <div class="ac-sheet__body">
                    <template v-if="!editing">
                        <div v-if="pinned.length" class="ac-pins">
                            <button v-for="key in pinned" :key="key" type="button" class="ac-pin" @click="openPinnedEntry(key)">
                                {{ labels[key] }}
                            </button>
                        </div>
                        <div v-else class="ac-empty">暂未固定常用入口，点击右上角「管理入口」添加</div>
                    </template>
                    <div v-else class="ac-pins-editor">
                        <van-checkbox-group v-model="draftPinned" :max="6" class="ac-pins-editor__group" :disabled="savingPins">
                            <van-checkbox v-for="(label, key) in labels" :key="key" :name="key" shape="square">{{ label }}</van-checkbox>
                        </van-checkbox-group>
                        <div v-if="pinsError" class="ac-pins-editor__error">{{ pinsError }}</div>
                        <div class="ac-hint">按勾选顺序排列，最多选择 6 项，保存后生效</div>
                        <div class="ac-pins-editor__actions">
                            <van-button size="small" type="primary" :loading="savingPins" @click="savePins">保存顺序</van-button>
                            <van-button size="small" :disabled="savingPins" @click="editing = false">取消</van-button>
                        </div>
                    </div>
                </div>
            </div>
        </van-popup>
    </div>
</template>

<script>
import {
    actReminderEvent,
    getActionCenter,
    getActionCenterPreferences,
    listActionCenterSpaces,
    retryChargeFailure,
    saveActionCenterPreferences
} from '@/api/px/life/actionCenter'
import { updateDo } from '@/api/px/life/todo'
import { createActionMutations } from '@/utils/actionCenterMutations'
import { createLatestLoader, parsePinned } from '@/utils/actionCenterState'
import CommemorationPreparations from './CommemorationPreparations.vue'
import { showToast } from '@/mobile/utils/ui'
import { isForbidden } from '@/utils/request'

const ENTRY_PATHS = {
    todo: '/m/todo',
    meal: '/m/meal-plan',
    shopping: '/m/shopping-list',
    bookkeeping: '/m/bookkeeping',
    diary: '/m/diary',
    report: '/m/report'
}

const REMINDER_EVENT_URL = /^\/reminder\/events\/([^/]+)\/(read|snooze|dismiss)$/
const CHARGE_FAILURE_URL = /^\/charge\/instances\/failures\/([^/]+)\/(retry|dismiss)$/

function makeMutationRequest(config) {
    const url = String(config.url || '')
    const reminderEvent = url.match(REMINDER_EVENT_URL)
    if (reminderEvent) return actReminderEvent(reminderEvent[1], reminderEvent[2], config.data)
    const chargeFailure = url.match(CHARGE_FAILURE_URL)
    if (chargeFailure) return retryChargeFailure(chargeFailure[1], chargeFailure[2])
    if (url === '/admin/toDo' && config.method === 'put') return updateDo(config.data)
    return Promise.reject(new Error('未知行动中心操作：' + url))
}

export default {
    name: 'MHomeActionCenter',
    components: { CommemorationPreparations },
    props: { initialState: Object },
    emits: ['ready', 'navigate-from-menu', 'forbidden'],
    data() {
        return {
            data: {},
            loading: false,
            hasLoadedOnce: false,
            hasSettled: false,
            busyItems: {},
            mutations: null,
            loader: null,
            draftPinned: [],
            savingPins: false,
            preferencesReady: false,
            pinsError: '',
            error: '',
            spaces: [],
            spaceIndex: 0,
            spaceVisible: false,
            entriesSheetVisible: false,
            page: 1,
            expanded: false,
            pinned: [],
            prefRevision: 0,
            editing: false,
            activeSection: 'todo',
            userSelectedSection: false,
            isNarrow: typeof window !== 'undefined' ? window.innerWidth < 600 : true,
            resizeObserver: null,
            todayLabel: new Date().toLocaleDateString('zh-CN', {
                month: 'long',
                day: 'numeric',
                weekday: 'long'
            }),
            labels: {
                todo: '待办',
                meal: '本周吃饭',
                shopping: '购物',
                bookkeeping: '记账',
                diary: '日记',
                report: '月末复盘'
            },
            states: { open: '待处理', snoozed: '稍后提醒', resolved: '已处理', cancelled: '已结束' }
        }
    },
    computed: {
        spaceLabels() {
            return ['私人空间', ...this.spaces.map(group => group.group_name)]
        },
        overdueTodos() {
            return (this.data.todos || []).filter(todo => this.isOverdue(todo))
        },
        upcomingTodos() {
            return (this.data.todos || []).filter(todo => !this.isOverdue(todo))
        },
        visibleEvents() {
            return (this.data.reminders || []).filter(event => ['open', 'snoozed'].includes(event.state))
        },
        urgentCount() {
            return this.overdueTodos.length + (this.data.generationFailures || []).length
        },
        sectionTabs() {
            return [
                { key: 'urgent', label: '必须处理', tone: 'danger', count: this.urgentCount },
                { key: 'todo', label: '到期待办', tone: 'primary', count: this.upcomingTodos.length },
                { key: 'meal', label: '今日餐饮', tone: 'success', count: (this.data.meals || []).length },
                { key: 'commemoration', label: '纪念日准备', tone: 'info', count: (this.data.commemorations || []).length },
                { key: 'reminder', label: '提醒事项', tone: 'plain', count: this.visibleEvents.length }
            ]
        },
        currentTab() {
            return this.sectionTabs.find(t => t.key === this.activeSection) || this.sectionTabs[1]
        }
    },
    created() {
        const state = this.initialState
        if (state) {
            this.activeSection = state.section
            this.userSelectedSection = true
            this.page = state.page
            this.expanded = state.expanded
        }
        this.mutations = createActionMutations({
            request: makeMutationRequest,
            refresh: () => this.load(),
            onBusy: (key, value) => {
                this.busyItems = { ...this.busyItems, [key]: value }
            },
            onError: message => {
                this.error = message
            },
            makeId: () => `reminder_${Date.now()}_${Math.random().toString(36).slice(2)}`
        })
        this.loader = createLatestLoader({
            fetch: params => getActionCenter(params),
            onStart: () => {
                this.loading = true
                this.error = ''
                this.data = {}
            },
            onData: response => {
                this.data = response.data || {}
                this.hasLoadedOnce = true
                this.error = this.data.partialErrors && this.data.partialErrors.length ? '部分内容暂时无法加载，请刷新重试' : ''
                if (!this.userSelectedSection) {
                    const hasUrgent = this.overdueTodos.length > 0 || (this.data.generationFailures || []).length > 0
                    this.activeSection = hasUrgent ? 'urgent' : 'todo'
                }
            },
            onError: error => {
                if (isForbidden(error)) this.$emit('forbidden')
                this.error = '行动中心加载失败，请联网重试'
            },
            onSettled: () => {
                this.loading = false
                this.hasSettled = true
                this.$nextTick(() => this.$emit('ready'))
            }
        })
    },
    mounted() {
        this.measureWidth()
        if (typeof ResizeObserver !== 'undefined' && this.$refs.root) {
            this.resizeObserver = new ResizeObserver(() => this.measureWidth())
            this.resizeObserver.observe(this.$refs.root)
        }
        const groupId = this.initialState?.groupId
        if (groupId == null) this.load()
        Promise.allSettled([listActionCenterSpaces(), getActionCenterPreferences()]).then(results => {
            if (results[0].status === 'fulfilled') this.spaces = results[0].value.data || []
            if (groupId != null) {
                this.spaceIndex = this.spaces.findIndex(group => String(group.id) === String(groupId)) + 1
                if (!this.spaceIndex) this.page = 1
                this.load()
            }
            if (results[1].status === 'fulfilled') {
                this.pinned = parsePinned(results[1].value.data?.entries_json, this.labels)
                this.prefRevision = results[1].value.data?.revision || 0
            }
            this.preferencesReady = true
        })
    },
    beforeUnmount() {
        this.loader.invalidate()
        this.mutations.dispose()
        if (this.resizeObserver) this.resizeObserver.disconnect()
    },
    methods: {
        getReturnSnapshot() {
            return {
                groupId: this.spaces[this.spaceIndex - 1]?.id ?? null,
                section: this.activeSection,
                page: this.page,
                expanded: this.expanded
            }
        },
        openPinnedEntry(key) {
            this.$emit('navigate-from-menu')
            this.entriesSheetVisible = false
            this.go(key)
        },
        measureWidth() {
            if (!this.$refs.root) return
            this.isNarrow = this.$refs.root.clientWidth < 520
        },
        selectSection(key) {
            this.userSelectedSection = true
            this.activeSection = key
            if (this.$refs.scrollEl) this.$refs.scrollEl.scrollTop = 0
        },
        isOverdue(todo) {
            if (!todo || !todo.planEndTime) return false
            return new Date(todo.planEndTime.replace(/-/g, '/')).getTime() < Date.now()
        },
        shortTime(value) {
            return value ? String(value).slice(5, 16) : ''
        },
        go(key) {
            const path = ENTRY_PATHS[key]
            if (path && this.$router.resolve(path).matched.length > 0) {
                this.$router.push(path)
            } else {
                showToast('功能即将上线')
            }
        },
        onSpaceConfirm({ selectedOptions, selectedIndexes }) {
            let index = selectedIndexes && selectedIndexes[0]
            if (index == null) {
                index = this.spaceLabels.findIndex(label => label === selectedOptions[0])
            }
            this.spaceVisible = false
            if (index < 0 || index === this.spaceIndex) return
            this.switchSpace(index)
        },
        switchSpace(index) {
            this.mutations.contextChanged()
            this.spaceIndex = index
            this.data = {}
            this.page = 1
            this.expanded = false
            this.userSelectedSection = false
            this.load()
        },
        openEditPins() {
            if (this.savingPins || !this.preferencesReady) return
            this.draftPinned = [...this.pinned]
            this.pinsError = ''
            this.editing = true
        },
        async savePins() {
            if (this.savingPins) return
            this.savingPins = true
            this.pinsError = ''
            const entries = [...this.draftPinned]
            try {
                const response = await saveActionCenterPreferences({ entries, expectedRevision: this.prefRevision })
                this.prefRevision = response.data.revision
                this.pinned = entries
                this.editing = false
            } catch (e) {
                this.pinsError = '保存失败，选择已保留；如在其他设备修改过，请刷新页面后重试'
            } finally {
                this.savingPins = false
            }
        },
        turn(delta) {
            this.page += delta
            this.load()
        },
        load() {
            return this.loader.run({
                scope: this.spaceIndex === 0 ? 'personal' : 'group',
                groupId: this.spaceIndex === 0 ? undefined : this.spaces[this.spaceIndex - 1].id,
                page: this.page
            })
        },
        retryCharge(failure, action) {
            return this.mutations.run(`charge:${failure.id}`, action, () => ({
                url: `/charge/instances/failures/${failure.id}/${action}`,
                method: 'post'
            }))
        },
        complete(todo) {
            return this.mutations.run(`todo:${todo.id}`, 'complete', () => ({
                url: '/admin/toDo',
                method: 'put',
                data: { id: todo.id, status: true, kanbanStatus: 2 }
            }))
        },
        act(event, action) {
            return this.mutations.run(`reminder:${event.id}`, `${action}:${event.revision}`, ({ id, now }) => ({
                url: `/reminder/events/${event.id}/${action}`,
                method: 'post',
                data: {
                    requestId: id,
                    expectedRevision: event.revision,
                    until: action === 'snooze' ? new Date(now + 3600000).toISOString() : null
                }
            }))
        }
    }
}
</script>

<style lang="scss" scoped>
.action-center {
    flex: 1 1 0;
    height: 100%;
    min-height: 0;
    margin-bottom: 0;
    padding: 12px;
    display: flex;
    flex-direction: column;
    gap: 10px;
    overflow: hidden;
    box-sizing: border-box;
}

.ac-head {
    flex: none;
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 8px;
    flex-wrap: wrap;

    &__left {
        min-width: 0;
    }

    &__title {
        font-size: 16px;
        font-weight: 700;
        color: var(--pnkx-text);
    }

    &__date {
        margin-top: 2px;
        font-size: 11px;
        color: var(--pnkx-text-muted);
    }

    &__controls {
        display: flex;
        align-items: center;
        gap: 6px;
        flex-wrap: wrap;
    }
}

.ac-pill-btn {
    min-height: 36px;
    padding: 0 10px;
    font-size: 12px;
    font-weight: 600;
    color: var(--pnkx-primary);
    background: var(--pnkx-primary-soft);
    border: 1px solid var(--pnkx-border);
    border-radius: 999px;
    cursor: pointer;
    white-space: nowrap;

    &:disabled { opacity: 0.6; }
}

.ac-section-bar {
    flex: none;
    min-height: 40px;
    display: flex;
    align-items: center;
}

.ac-section-tabs {
    display: flex;
    align-items: center;
    gap: 6px;
    width: 100%;
    overflow-x: auto;
    scrollbar-width: none;
    &::-webkit-scrollbar { display: none; }
}

.ac-section-tab {
    flex: 1 1 0;
    display: inline-flex;
    align-items: center;
    justify-content: center;
    gap: 4px;
    min-height: 40px;
    padding: 4px 8px;
    border: 1px solid var(--pnkx-border);
    border-radius: 10px;
    background: var(--pnkx-surface-muted);
    color: var(--pnkx-text-secondary);
    font-size: 12px;
    font-weight: 600;
    white-space: nowrap;
    cursor: pointer;

    &.is-active {
        background: var(--pnkx-primary-soft);
        border-color: var(--pnkx-primary);
        color: var(--pnkx-primary);
    }

    &.is-urgent.is-active {
        background: var(--pnkx-danger-soft);
        border-color: var(--pnkx-danger);
        color: var(--pnkx-danger);
    }
}

.ac-section-select {
    width: 100%;
    min-height: 40px;
    padding: 4px 10px;
    border: 1px solid var(--pnkx-border);
    border-radius: 10px;
    background: var(--pnkx-surface-muted);
    color: var(--pnkx-text);
    font-size: 13px;
    font-weight: 600;
}

.ac-panel {
    flex: 1 1 0;
    min-height: 0;
    display: flex;
    flex-direction: column;
    border: 1px solid var(--pnkx-border-soft);
    border-radius: 10px;
    background: var(--pnkx-bg);
    overflow: hidden;

    &__head {
        flex: none;
        display: flex;
        align-items: center;
        gap: 6px;
        min-height: 38px;
        padding: 4px 10px;
        background: var(--pnkx-surface);
        border-bottom: 1px solid var(--pnkx-border-soft);
    }

    &__title {
        font-size: 14px;
        font-weight: 600;
        color: var(--pnkx-text);
    }

    &__body {
        flex: 1 1 0;
        min-height: 0;
        overflow-y: auto;
        overflow-x: hidden;
        overscroll-behavior: contain;
        padding: 8px 10px;
    }

    &__footer {
        flex: none;
        display: flex;
        align-items: center;
        justify-content: space-between;
        min-height: 38px;
        padding: 2px 10px;
        background: var(--pnkx-surface);
        border-top: 1px solid var(--pnkx-border-soft);
    }
}

.ac-footer-btn {
    background: transparent;
    border: 0;
    padding: 4px 0;
    min-height: 36px;
    color: var(--pnkx-primary);
    font-size: 12px;
    font-weight: 600;
    cursor: pointer;
}

.ac-dot {
    width: 7px;
    height: 7px;
    border-radius: 50%;
    flex: none;

    &--danger { background: var(--pnkx-danger); }
    &--success { background: var(--pnkx-success); }
    &--primary { background: var(--pnkx-primary); }
    &--info { background: var(--pnkx-info); }
    &--plain { background: var(--pnkx-text-muted); }
}

.ac-count {
    min-width: 18px;
    padding: 0 5px;
    font-size: 11px;
    line-height: 17px;
    color: var(--pnkx-text-muted);
    text-align: center;
    background: var(--pnkx-surface-muted);
    border-radius: 999px;

    &--danger {
        color: var(--pnkx-text-inverse);
        background: var(--pnkx-danger);
    }
}

.ac-note {
    flex: none;
    font-size: 12px;
    color: var(--pnkx-text-muted);
    text-align: center;
    padding: 6px 0;

    &--error { color: var(--pnkx-danger); }
}

.ac-item {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 10px;
    padding: 9px 10px;
    margin-bottom: 8px;
    background: var(--pnkx-surface);
    border: 1px solid var(--pnkx-border-soft);
    border-radius: 10px;

    &:last-child { margin-bottom: 0; }

    &--overdue {
        background: var(--pnkx-danger-soft);
        border-color: var(--pnkx-danger);

        .ac-item__title { color: var(--pnkx-danger); }
    }

    &--warning {
        background: var(--pnkx-warning-soft);
        border-color: var(--pnkx-warning);
    }

    &__main {
        flex: 1;
        min-width: 0;
    }

    &__title {
        font-size: 13px;
        font-weight: 600;
        color: var(--pnkx-text);
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
    }

    &__meta {
        display: flex;
        align-items: center;
        gap: 6px;
        flex-wrap: wrap;
        margin-top: 4px;
    }

    &__actions {
        display: flex;
        align-items: center;
        flex-wrap: wrap;
        justify-content: flex-end;
        gap: 4px;
    }
}

.ac-chip {
    padding: 1px 7px;
    font-size: 11px;
    border-radius: 999px;
    color: var(--pnkx-text-secondary);
    background: var(--pnkx-surface-muted);
}

.ac-tag {
    padding: 1px 6px;
    font-size: 11px;
    border-radius: 4px;
    color: var(--pnkx-text-muted);
    background: var(--pnkx-surface-muted);

    &--danger { color: var(--pnkx-text-inverse); background: var(--pnkx-danger); }
    &--primary { color: var(--pnkx-primary); background: var(--pnkx-primary-soft); }
}

.ac-link {
    font-size: 12px;
    color: var(--pnkx-primary);
    flex-shrink: 0;
}

.ac-empty {
    padding: 20px 0;
    text-align: center;
    font-size: 12px;
    color: var(--pnkx-text-muted);
}

.ac-pager {
    display: flex;
    align-items: center;
    gap: 8px;

    &__num { font-size: 12px; color: var(--pnkx-text-secondary); }
}

/* Native sheet for common entries & editing */
.ac-sheet {
    padding: 16px 16px calc(16px + env(safe-area-inset-bottom));
    max-height: 70vh;
    display: flex;
    flex-direction: column;

    &__head {
        display: flex;
        align-items: center;
        justify-content: space-between;
        font-size: 15px;
        font-weight: 700;
        color: var(--pnkx-text);
        margin-bottom: 12px;
    }

    &__action {
        border: 0;
        background: transparent;
        color: var(--pnkx-primary);
        font-size: 13px;
        font-weight: 600;
        min-height: 36px;
    }

    &__body {
        overflow-y: auto;
        overscroll-behavior: contain;
    }
}

.ac-pins {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
}

.ac-pin {
    min-height: 40px;
    padding: 0 14px;
    font-size: 13px;
    font-weight: 600;
    color: var(--pnkx-primary);
    background: var(--pnkx-primary-soft);
    border: 0;
    border-radius: 999px;
}

.ac-pins-editor {
    &__group {
        display: grid;
        grid-template-columns: repeat(2, minmax(0, 1fr));
        gap: 10px;
    }

    &__error {
        margin-top: 8px;
        font-size: 12px;
        color: var(--pnkx-danger);
    }

    &__actions {
        display: flex;
        gap: 8px;
        margin-top: 12px;
    }
}

.ac-hint {
    margin-top: 8px;
    font-size: 11px;
    color: var(--pnkx-text-muted);
}
</style>
