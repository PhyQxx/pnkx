<template>
    <section ref="acRoot" class="action-center">
        <!-- Fixed Header: Title + Space + Common Entries / Manage + Refresh -->
        <header class="ac-header">
            <div class="ac-header__left">
                <h2 class="ac-title">今天要处理</h2>
                <div class="ac-header__meta">
                    <span class="ac-subtitle">{{ todayLabel }}</span>
                    <span v-if="summary.overdue" class="ac-chip ac-chip--danger">逾期 {{ summary.overdue }}</span>
                    <span v-if="summary.todos" class="ac-chip ac-chip--primary">待办 {{ summary.todos }}</span>
                    <span v-if="summary.failures" class="ac-chip ac-chip--warning">出账失败 {{ summary.failures }}</span>
                    <span v-if="summary.reminders" class="ac-chip ac-chip--plain">提醒 {{ summary.reminders }}</span>
                    <span v-if="summary.commemorations" class="ac-chip ac-chip--commemoration">纪念日 {{ summary.commemorations }}</span>
                </div>
            </div>
            <div class="ac-header__controls">
                <select v-model="space" aria-label="切换空间" class="ac-control ac-space" @change="changeSpace">
                    <option value="personal">私人空间</option>
                    <option v-for="g in spaces" :key="g.id" :value="String(g.id)">{{ g.group_name }}</option>
                </select>

                <div ref="entriesWrapRef" class="ac-menu-wrap">
                    <button
                        ref="entriesTriggerRef"
                        type="button"
                        class="ac-control"
                        aria-haspopup="menu"
                        :aria-expanded="entriesMenuOpen"
                        @click="toggleEntriesMenu"
                    >
                        常用入口 <span aria-hidden="true">▾</span>
                    </button>
                    <div v-if="entriesMenuOpen" class="ac-menu" role="menu" aria-label="常用入口与工具">
                        <template v-if="visiblePins.length">
                            <button
                                v-for="key in visiblePins"
                                :key="key"
                                type="button"
                                role="menuitem"
                                class="ac-menu-item"
                                :data-workbench-trigger="'center-pin-' + key"
                                @click="entriesMenuOpen = false; go(key)"
                            >
                                {{ entryLabels[key] }}
                            </button>
                            <div class="ac-menu-divider" role="separator"></div>
                        </template>
                        <button
                            type="button"
                            role="menuitem"
                            class="ac-menu-item ac-menu-item--accent"
                            :disabled="!preferencesReady || savingPins"
                            @click="openPinsDialog"
                        >
                            管理入口
                        </button>
                        <template v-if="space === 'personal'">
                            <div class="ac-menu-divider" role="separator"></div>
                            <button type="button" role="menuitem" class="ac-menu-item" @click="entriesMenuOpen = false; extraDialog = 'charges'">
                                周期账单：待确认与历史
                            </button>
                            <button type="button" role="menuitem" class="ac-menu-item" @click="entriesMenuOpen = false; extraDialog = 'plans'">
                                AI 与报告操作计划
                            </button>
                        </template>
                    </div>
                </div>

                <button
                    type="button"
                    class="ac-control"
                    :disabled="!preferencesReady || savingPins"
                    @click="openPinsDialog"
                >
                    管理入口
                </button>

                <button
                    type="button"
                    class="ac-icon-btn"
                    aria-label="刷新行动中心"
                    :disabled="loading"
                    @click="load"
                >
                    <el-icon aria-hidden="true"><Refresh /></el-icon>
                </button>
            </div>
        </header>

        <!-- Section Switcher: Wide visible buttons / Narrow selector -->
        <nav class="ac-sections-bar" aria-label="行动中心分区">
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
                    <span class="ac-dot" :class="'ac-dot--' + tab.tone"></span>
                    <span>{{ tab.label }}</span>
                    <span class="ac-count" :class="{ 'ac-count--danger': tab.key === 'urgent' && tab.count > 0 }">{{ tab.count }}</span>
                </button>
            </div>
            <select v-else v-model="activeSection" aria-label="行动中心分区" class="ac-control ac-section-select" @change="userSelectedSection = true">
                <option v-for="tab in sectionTabs" :key="tab.key" :value="tab.key">
                    {{ tab.label }}（{{ tab.count }}）
                </option>
            </select>
        </nav>

        <!-- Single Main Action Card (3-segment: card head / scrollable list / footer) -->
        <div class="ac-card" :aria-busy="loading">
            <header class="ac-card__head" tabindex="-1" data-wb-center-heading>
                <div class="ac-card__title">
                    <span class="ac-dot" :class="'ac-dot--' + currentTab.tone"></span>
                    <h3>{{ currentTab.label }}</h3>
                    <span class="ac-count" :class="{ 'ac-count--danger': currentTab.key === 'urgent' && currentTab.count > 0 }">{{ currentTab.count }}</span>
                </div>
                <div class="ac-card__actions">
                    <button
                        v-if="activeSection === 'todo' && canOpen('todo')"
                        type="button"
                        class="ac-link-btn"
                        data-workbench-trigger="center-todo"
                        @click="go('todo')"
                    >
                        查看待办 ›
                    </button>
                    <button
                        v-if="activeSection === 'meal' && canOpen('meal')"
                        type="button"
                        class="ac-link-btn"
                        data-workbench-trigger="center-meal"
                        @click="go('meal')"
                    >
                        查看餐饮计划 ›
                    </button>
                </div>
            </header>

            <el-alert v-if="error" :title="error" type="error" :closable="false" class="ac-error" />

            <div ref="scrollEl" class="ac-card__body" data-wb-scroll="center">
                <p v-if="loading && !hasLoadedOnce" class="loading-note" role="status">正在加载当前空间，稍候即可处理事项…</p>

                <!-- 必须处理 -->
                <template v-else-if="activeSection === 'urgent'">
                    <template v-if="overdueTodos.length || (data.generationFailures || []).length">
                        <div v-for="(todo, index) in overdueTodos" :key="'overdue-' + todo.id" class="ac-item ac-item--overdue" :style="{ '--i': index }">
                            <div class="ac-item__main">
                                <div class="ac-item__title" :title="todo.content">{{ todo.content }}</div>
                                <el-button v-if="(todo.label || '').split(',').map(x => x.trim()).includes('采购')" link type="primary" @click="shoppingTodo = todo">采购清单与进度</el-button>
                                <div class="ac-item__meta">
                                    <span class="ac-chip ac-chip--plain">{{ shortTime(todo.planEndTime) }}</span>
                                    <span class="ac-tag ac-tag--danger">已逾期</span>
                                </div>
                            </div>
                            <el-button
                                v-if="data.canEdit"
                                size="small"
                                type="danger"
                                round
                                :disabled="loading || busyItems['todo:' + todo.id]"
                                @click="complete(todo)"
                            >完成</el-button>
                        </div>
                        <feature-gate feature="chargeInstanceV2">
                            <div v-for="(f, index) in data.generationFailures || []" :key="'failure-' + f.id" class="ac-item ac-item--warning" :style="{ '--i': overdueTodos.length + index }">
                                <div class="ac-item__main">
                                    <div class="ac-item__title">{{ f.source_name }} · {{ f.due_date }}</div>
                                    <div class="ac-item__meta">
                                        <span class="ac-chip ac-chip--plain">已尝试 {{ f.attempt_count }} 次</span>
                                        <span class="ac-chip ac-chip--plain">下次不早于 {{ shortTime(f.next_retry_at) || '下一轮调度' }}</span>
                                    </div>
                                </div>
                                <div class="ac-item__actions">
                                    <el-button size="small" round :disabled="busyItems['charge:' + f.id]" @click="retryCharge(f, 'retry')">重试</el-button>
                                    <el-button link size="small" :disabled="busyItems['charge:' + f.id]" @click="retryCharge(f, 'dismiss')">忽略</el-button>
                                </div>
                            </div>
                        </feature-gate>
                    </template>
                    <p v-else class="ac-empty" role="status">当前没有逾期或失败的必须处理事项</p>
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
                            <div class="ac-item__title" :title="todo.content">{{ todo.content }}</div>
                            <el-button v-if="(todo.label || '').split(',').map(x => x.trim()).includes('采购')" link type="primary" @click="shoppingTodo = todo">采购清单与进度</el-button>
                            <div class="ac-item__meta">
                                <span class="ac-chip ac-chip--plain">{{ shortTime(todo.planEndTime) }}</span>
                            </div>
                        </div>
                        <el-button
                            v-if="data.canEdit"
                            size="small"
                            type="primary"
                            round
                            :disabled="loading || busyItems['todo:' + todo.id]"
                            @click="complete(todo)"
                        >完成</el-button>
                    </div>
                    <p v-if="!loading && !error && !upcomingTodos.length" class="ac-empty" role="status">
                        {{ overdueTodos.length ? '当前页的逾期待办已列在“必须处理”分区中' : '当前页暂无到期待办' }}
                    </p>
                </template>

                <!-- 今日餐饮 -->
                <template v-else-if="activeSection === 'meal'">
                    <div v-for="m in data.meals || []" :key="m.id" class="ac-item">
                        <div class="ac-item__main">
                            <div class="ac-item__title" :title="m.title">{{ m.title }}</div>
                            <div class="ac-item__meta"><span class="ac-chip ac-chip--plain">{{ m.servings }} 份</span></div>
                        </div>
                        <el-button v-if="canOpen('meal')" link type="primary" :data-workbench-trigger="'center-plan-' + m.id" @click="go('meal')">查看计划</el-button>
                    </div>
                    <p v-if="!loading && !error && !(data.meals || []).length" class="ac-empty" role="status">今天暂无餐饮计划</p>
                </template>

                <!-- 纪念日准备 -->
                <template v-else-if="activeSection === 'commemoration'">
                    <commemoration-preparations
                        v-if="(data.commemorations || []).length"
                        :items="data.commemorations"
                        :can-edit="data.canEdit"
                        @changed="load"
                    />
                    <p v-else class="ac-empty" role="status">未来 30 天暂无纪念日准备事项</p>
                </template>

                <!-- 提醒事项 -->
                <template v-else-if="activeSection === 'reminder'">
                    <feature-gate feature="reminderEventV2">
                        <template v-if="space === 'personal'">
                            <div v-for="event in activeReminders" :key="event.id" class="ac-item">
                                <div class="ac-item__main">
                                    <div class="ac-item__title" :title="event.title">{{ event.title }}</div>
                                    <div class="ac-item__meta">
                                        <span class="ac-tag" :class="event.state === 'open' ? 'ac-tag--primary' : 'ac-tag--info'">
                                            {{ states[event.state] || event.state }}
                                        </span>
                                        <span class="ac-chip ac-chip--plain">{{ event.readAt ? '已读' : '未读' }}</span>
                                    </div>
                                </div>
                                <div class="ac-item__actions">
                                    <el-button
                                        v-if="!event.readAt"
                                        link
                                        size="small"
                                        :disabled="busyItems['reminder:' + event.id]"
                                        @click="act(event, 'read')"
                                    >标记已读</el-button>
                                    <template v-if="['open', 'snoozed'].includes(event.state)">
                                        <el-button link size="small" :disabled="busyItems['reminder:' + event.id]" @click="act(event, 'snooze')">一小时后提醒</el-button>
                                        <el-button link size="small" :disabled="busyItems['reminder:' + event.id]" @click="act(event, 'dismiss')">忽略本次</el-button>
                                    </template>
                                </div>
                            </div>
                            <p v-if="!loading && !error && !activeReminders.length" class="ac-empty" role="status">当前暂无待处理提醒事项</p>
                        </template>
                        <p v-else class="ac-empty" role="status">家庭空间不展示个人提醒事项</p>
                    </feature-gate>
                </template>
            </div>

            <footer v-if="showCardFooter" class="ac-card__footer">
                <template v-if="activeSection === 'todo'">
                    <button v-if="data.todoCount > 5" type="button" class="ac-link-btn" @click="expanded = !expanded">
                        {{ expanded ? '收起' : `查看全部（${data.todoCount}）` }}
                    </button>
                    <el-pagination
                        v-if="expanded && data.todoCount > 20"
                        v-model:current-page="page"
                        :page-size="20"
                        :total="data.todoCount"
                        layout="prev,pager,next"
                        small
                        @current-change="load"
                    />
                </template>
                <button v-else-if="canOpen('bookkeeping') && space === 'personal'" type="button" class="ac-link-btn" data-workbench-trigger="center-bookkeeping" @click="go('bookkeeping')">
                    查看生活账本 ›
                </button>
            </footer>
        </div>

        <!-- 原生弹层：管理常用入口（内部可滚动） -->
        <el-dialog v-model="editing" title="管理常用入口" width="min(460px, 92vw)" append-to-body>
            <div class="ac-pins-dialog-body">
                <el-checkbox-group v-model="draftPinned" :max="6" :disabled="savingPins" class="ac-pins-checkboxes">
                    <el-checkbox v-for="(label, key) in entryLabels" :key="key" :label="key">{{ label }}</el-checkbox>
                </el-checkbox-group>
                <el-alert v-if="pinsError" :title="pinsError" type="error" :closable="false" class="ac-pins-error" />
                <p class="ac-pins-hint">按勾选顺序排列，最多选择 6 项，保存后生效。</p>
            </div>
            <template #footer>
                <el-button :disabled="savingPins" @click="editing = false">取消</el-button>
                <el-button type="primary" :loading="savingPins" @click="savePinned">保存顺序</el-button>
            </template>
        </el-dialog>

        <!-- 原生弹层：采购清单 -->
        <el-dialog :model-value="!!shoppingTodo" title="采购清单" width="min(600px, 94vw)" append-to-body @close="shoppingTodo = null">
            <todo-shopping v-if="shoppingTodo" :todo-id="shoppingTodo.id" :completed="!!shoppingTodo.status" @completed="shoppingTodo = null; load()" />
        </el-dialog>

        <!-- 原生弹层：周期账单 / 操作计划 -->
        <el-dialog :model-value="!!extraDialog" :title="extraDialog === 'charges' ? '周期账单：待确认与历史' : 'AI 与报告操作计划'" width="min(720px, 94vw)" append-to-body @close="extraDialog = null">
            <div class="ac-extra-dialog-body">
                <feature-gate v-if="extraDialog === 'charges'" feature="chargeInstanceV2"><charge-instances /></feature-gate>
                <feature-gate v-if="extraDialog === 'plans'" feature="operationPlanV2"><operation-plans /></feature-gate>
            </div>
        </el-dialog>
    </section>
</template>

<script setup>
import { ref, computed, nextTick, onMounted, onBeforeUnmount, watch } from 'vue';
import { createLatestLoader, parsePinned } from '../utils/actionCenterState';
import { useRouter } from 'vue-router';
import { createActionMutations } from '../utils/actionCenterMutations';
import { Refresh } from '@element-plus/icons-vue';
import request, { isForbidden } from '@/utils/request';
import TodoShopping from '@/components/TodoShopping.vue';
import ChargeInstances from '@/components/ChargeInstances.vue';
import OperationPlans from '@/components/OperationPlans.vue';
import CommemorationPreparations from '@/components/CommemorationPreparations.vue';

const props = defineProps({
    authorizedEntries: Object,
    initialState: Object
});
const emit = defineEmits(['navigate', 'forbidden', 'ready']);

const acRoot = ref(null);
const scrollEl = ref(null);
const entriesWrapRef = ref(null);
const entriesTriggerRef = ref(null);
const entriesMenuOpen = ref(false);
const extraDialog = ref(null);
const shoppingTodo = ref(null);
const isNarrow = ref(false);
const hasLoadedOnce = ref(false);
const hasSettled = ref(false);

const router = useRouter(),
    space = ref('personal'),
    spaces = ref([]),
    page = ref(1),
    expanded = ref(false),
    pinned = ref([]),
    editing = ref(false),
    prefRevision = ref(0),
    draftPinned = ref([]),
    savingPins = ref(false),
    preferencesReady = ref(false),
    pinsError = ref('');

const activeSection = ref('todo');
const userSelectedSection = ref(false);

const allEntryLabels = {
    todo: '待办',
    meal: '本周吃饭',
    shopping: '购物',
    bookkeeping: '记账',
    diary: '日记',
    report: '月末复盘'
};
const canOpen = key => !props.authorizedEntries || !!props.authorizedEntries[key];
const entryLabels = computed(() => Object.fromEntries(Object.entries(allEntryLabels).filter(([key]) => canOpen(key))));
const visiblePins = computed(() => pinned.value.filter(canOpen));

const menuKeys = {
    todo: ['px/life/todo', '待办事项'],
    meal: ['px/life/meal/index', 'px/life/lifeManager/index', '餐饮计划', '生活管家'],
    shopping: ['px/life/shopping/index', 'px/life/lifeManager/index', '购物清单', '生活管家'],
    bookkeeping: ['px/life/bookkeeping/record', '生活账本'],
    diary: ['px/life/diary', '日记'],
    report: ['px/life/report/index', 'px/life/lifeManager/index', '生活报告', '生活管家']
};
function go(key) {
    if (props.authorizedEntries) {
        if (canOpen(key)) emit('navigate', props.authorizedEntries[key]);
        return;
    }
    const routes = router.getRoutes();
    for (const id of menuKeys[key] || []) {
        const route = routes.find(
            (r) => r.meta?.viewPath === id || (!r.path.startsWith('/m/') && r.meta?.title === id)
        );
        if (route) {
            router.push(route.path);
            return;
        }
    }
}
function selectSection(key) {
    userSelectedSection.value = true;
    activeSection.value = key;
    if (scrollEl.value) scrollEl.value.scrollTop = 0;
}
function toggleEntriesMenu() {
    entriesMenuOpen.value = !entriesMenuOpen.value;
}
function openPinsDialog() {
    entriesMenuOpen.value = false;
    if (savingPins.value || !preferencesReady.value) return;
    draftPinned.value = [...visiblePins.value];
    pinsError.value = '';
    editing.value = true;
}
function changeSpace() {
    mutations.contextChanged();
    data.value = {};
    page.value = 1;
    expanded.value = false;
    userSelectedSection.value = false;
    load();
}
async function savePinned() {
    if (savingPins.value) return;
    savingPins.value = true;
    pinsError.value = '';
    const entries = [...draftPinned.value];
    try {
        const r = await request({
            url: '/life/action-center/preferences',
            method: 'put',
            data: { entries, expectedRevision: prefRevision.value }
        });
        prefRevision.value = r.data.revision;
        pinned.value = entries;
        editing.value = false;
    } catch {
        pinsError.value = '保存失败，选择已保留；如在其他设备修改过，请刷新页面后重试';
    } finally {
        savingPins.value = false;
    }
}

const data = ref({}),
    error = ref(''),
    loading = ref(false);
const states = { open: '待处理', snoozed: '稍后提醒', resolved: '已处理', cancelled: '已结束' };
const activeReminders = computed(() =>
    (data.value.reminders || []).filter((e) => ['open', 'snoozed'].includes(e.state))
);
const overdueTodos = computed(() => (data.value.todos || []).filter(isOverdue));
const upcomingTodos = computed(() => (data.value.todos || []).filter((t) => !isOverdue(t)));
const urgentCount = computed(() => overdueTodos.value.length + (data.value.generationFailures || []).length);
const summary = computed(() => ({
    overdue: overdueTodos.value.length,
    todos: data.value.todoCount || 0,
    failures: (data.value.generationFailures || []).length,
    reminders: activeReminders.value.length,
    commemorations: (data.value.commemorations || []).length
}));

const sectionTabs = computed(() => [
    { key: 'urgent', label: '必须处理', tone: 'danger', count: urgentCount.value },
    { key: 'todo', label: '到期待办', tone: 'primary', count: upcomingTodos.value.length },
    { key: 'meal', label: '今日餐饮', tone: 'success', count: (data.value.meals || []).length },
    { key: 'commemoration', label: '纪念日准备', tone: 'commemoration', count: (data.value.commemorations || []).length },
    { key: 'reminder', label: '提醒事项', tone: 'info', count: space.value === 'personal' ? activeReminders.value.length : 0 }
]);
const currentTab = computed(() => sectionTabs.value.find(t => t.key === activeSection.value) || sectionTabs.value[1]);
const showCardFooter = computed(() => {
    if (activeSection.value === 'todo') return (data.value.todoCount || 0) > 5;
    return canOpen('bookkeeping') && space.value === 'personal';
});

const todayLabel = new Date().toLocaleDateString('zh-CN', { month: 'long', day: 'numeric', weekday: 'long' });
function isOverdue(todo) {
    if (!todo?.planEndTime) return false;
    return new Date(todo.planEndTime.replace(/-/g, '/')).getTime() < Date.now();
}
function shortTime(value) {
    return value ? String(value).slice(5, 16) : '';
}

const loader = createLatestLoader({
    fetch: (params) => request({ url: '/life/action-center', params }),
    onStart: () => {
        loading.value = true;
        error.value = '';
        data.value = {};
    },
    onData: (r) => {
        data.value = r.data || {};
        hasLoadedOnce.value = true;
        if (data.value.partialErrors?.length) error.value = '部分内容暂时无法加载，请刷新重试';
        if (!userSelectedSection.value) {
            const hasUrgent = overdueTodos.value.length > 0 || (data.value.generationFailures || []).length > 0;
            activeSection.value = hasUrgent ? 'urgent' : 'todo';
        }
    },
    onError: (failure) => {
        if (isForbidden(failure)) emit('forbidden');
        error.value = '行动中心加载失败，请刷新重试';
    },
    onSettled: () => {
        loading.value = false;
        hasSettled.value = true;
        nextTick(() => emit('ready'));
    }
});
function load() {
    return loader.run({
        scope: space.value === 'personal' ? 'personal' : 'group',
        groupId: space.value === 'personal' ? undefined : space.value,
        page: page.value
    });
}
onBeforeUnmount(() => loader.invalidate());

const busyItems = ref({});
const mutations = createActionMutations({
    request,
    refresh: load,
    onBusy: (key, value) => {
        busyItems.value = { ...busyItems.value, [key]: value };
    },
    onError: (message) => {
        error.value = message;
    },
    makeId: () => `reminder_${Date.now()}_${Math.random().toString(36).slice(2)}`
});
onBeforeUnmount(() => mutations.dispose());

function retryCharge(f, action) {
    return mutations.run(`charge:${f.id}`, action, () => ({
        url: `/charge/instances/failures/${f.id}/${action}`,
        method: 'post'
    }));
}
function complete(t) {
    return mutations.run(`todo:${t.id}`, 'complete', () => ({
        url: '/admin/toDo',
        method: 'put',
        data: { id: t.id, status: true, kanbanStatus: 2 }
    }));
}
function act(e, action) {
    return mutations.run(`reminder:${e.id}`, `${action}:${e.revision}`, ({ id, now }) => ({
        url: `/reminder/events/${e.id}/${action}`,
        method: 'post',
        data: {
            requestId: id,
            expectedRevision: e.revision,
            until: action === 'snooze' ? new Date(now + 3600000).toISOString() : null
        }
    }));
}

function getReturnSnapshot() {
    return {
        section: activeSection.value,
        space: space.value,
        page: page.value,
        expanded: expanded.value
    };
}
function applyReturnSnapshot(snap) {
    if (!snap) return;
    if (snap.section) {
        activeSection.value = snap.section;
        userSelectedSection.value = true;
    }
    if (snap.page) page.value = snap.page;
    if (typeof snap.expanded === 'boolean') expanded.value = snap.expanded;
    if (snap.space) space.value = String(snap.space);
}
defineExpose({ getReturnSnapshot, load, hasSettled, loading });

watch(() => props.initialState, (snap) => {
    if (snap) applyReturnSnapshot(snap);
}, { immediate: true });

function handleOutsideClick(event) {
    if (entriesMenuOpen.value && !entriesWrapRef.value?.contains(event.target)) {
        entriesMenuOpen.value = false;
    }
}
function handleKeydown(event) {
    if (event.key === 'Escape' && entriesMenuOpen.value) {
        event.preventDefault();
        entriesMenuOpen.value = false;
        entriesTriggerRef.value?.focus({ preventScroll: true });
    }
}

let resizeObserver = null;
function measureWidth() {
    if (!acRoot.value) return;
    isNarrow.value = acRoot.value.clientWidth < 640;
}

onMounted(async () => {
    document.addEventListener('click', handleOutsideClick);
    document.addEventListener('keydown', handleKeydown);
    if (typeof ResizeObserver !== 'undefined' && acRoot.value) {
        resizeObserver = new ResizeObserver(measureWidth);
        resizeObserver.observe(acRoot.value);
    }
    nextTick(measureWidth);
    if (space.value === 'personal') load();
    const results = await Promise.allSettled([
        request({ url: '/life/action-center/spaces' }),
        request({ url: '/life/action-center/preferences' })
    ]);
    if (results[0].status === 'fulfilled') spaces.value = results[0].value.data || [];
    if (space.value !== 'personal') {
        if (!spaces.value.some(group => String(group.id) === space.value)) {
            space.value = 'personal';
            page.value = 1;
        }
        load();
    }
    if (results[1].status === 'fulfilled') {
        pinned.value = parsePinned(results[1].value.data?.entries_json, allEntryLabels);
        prefRevision.value = results[1].value.data?.revision || 0;
    }
    preferencesReady.value = true;
});
onBeforeUnmount(() => {
    document.removeEventListener('click', handleOutsideClick);
    document.removeEventListener('keydown', handleKeydown);
    resizeObserver?.disconnect();
    resizeObserver = null;
});
</script>

<style scoped>
.action-center {
    flex: 1 1 0;
    display: flex;
    flex-direction: column;
    gap: 12px;
    height: 100%;
    min-height: 0;
    min-width: 0;
    padding: 14px 16px;
    background: var(--pnkx-surface);
    border: 1px solid var(--pnkx-border);
    border-radius: 12px;
    color: var(--pnkx-text);
    overflow: hidden;
}

.ac-header {
    flex: none;
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: space-between;
    gap: 8px 12px;
}

.ac-header__left {
    display: flex;
    flex-direction: column;
    gap: 4px;
    min-width: 0;
}

.ac-title {
    margin: 0;
    font-size: 18px;
    font-weight: 700;
    line-height: 1.3;
    color: var(--pnkx-text);
}

.ac-header__meta {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    gap: 6px;
}

.ac-subtitle {
    font-size: 12px;
    color: var(--pnkx-text-secondary);
}

.ac-header__controls {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    gap: 8px;
}

.ac-control {
    display: inline-flex;
    align-items: center;
    justify-content: center;
    gap: 4px;
    min-height: 40px;
    padding: 4px 12px;
    border: 1px solid var(--pnkx-border);
    border-radius: 8px;
    background: var(--pnkx-surface);
    color: var(--pnkx-text);
    font: inherit;
    font-size: 13px;
    font-weight: 600;
    cursor: pointer;
}
.ac-control:hover {
    background: var(--pnkx-surface-muted);
    border-color: var(--pnkx-primary);
}
.ac-control:disabled {
    opacity: 0.6;
    cursor: not-allowed;
}

.ac-space {
    min-width: 120px;
}

.ac-icon-btn {
    display: inline-grid;
    place-items: center;
    width: 40px;
    height: 40px;
    border: 1px solid var(--pnkx-border);
    border-radius: 8px;
    background: var(--pnkx-surface);
    color: var(--pnkx-text-secondary);
    cursor: pointer;
}
.ac-icon-btn:hover {
    background: var(--pnkx-surface-muted);
    color: var(--pnkx-primary);
}

.ac-menu-wrap {
    position: relative;
}

.ac-menu {
    position: absolute;
    top: calc(100% + 6px);
    right: 0;
    z-index: 60;
    min-width: 184px;
    max-height: 300px;
    overflow-y: auto;
    padding: 6px;
    border: 1px solid var(--pnkx-border);
    border-radius: 10px;
    background: var(--pnkx-surface);
    box-shadow: var(--pnkx-shadow-3, 0 8px 24px rgba(15, 23, 42, 0.14));
    display: flex;
    flex-direction: column;
    gap: 2px;
}

.ac-menu-item {
    display: flex;
    align-items: center;
    width: 100%;
    min-height: 38px;
    padding: 6px 10px;
    border: 0;
    border-radius: 8px;
    background: transparent;
    color: var(--pnkx-text);
    font: inherit;
    font-size: 13px;
    font-weight: 600;
    text-align: left;
    cursor: pointer;
    white-space: nowrap;
}
.ac-menu-item:hover {
    background: var(--pnkx-surface-muted);
    color: var(--pnkx-primary);
}
.ac-menu-item--accent {
    color: var(--pnkx-primary);
}
.ac-menu-divider {
    height: 1px;
    margin: 4px 6px;
    background: var(--pnkx-border);
}

/* Section tabs / selector */
.ac-sections-bar {
    flex: none;
    min-height: 44px;
    display: flex;
    align-items: center;
}

.ac-section-tabs {
    display: flex;
    align-items: center;
    gap: 8px;
    width: 100%;
    overflow-x: auto;
    scrollbar-width: none;
}
.ac-section-tabs::-webkit-scrollbar {
    display: none;
}

.ac-section-tab {
    flex: 1 1 0;
    display: inline-flex;
    align-items: center;
    justify-content: center;
    gap: 6px;
    min-height: 44px;
    padding: 6px 10px;
    border: 1px solid var(--pnkx-border);
    border-radius: 10px;
    background: var(--pnkx-surface-muted);
    color: var(--pnkx-text-secondary);
    font: inherit;
    font-size: 13px;
    font-weight: 600;
    white-space: nowrap;
    cursor: pointer;
}
.ac-section-tab:hover {
    color: var(--pnkx-text);
    border-color: var(--pnkx-primary);
}
.ac-section-tab.is-active {
    background: var(--pnkx-primary-soft);
    border-color: var(--pnkx-primary);
    color: var(--pnkx-primary);
}
.ac-section-tab.is-urgent.is-active {
    background: var(--pnkx-danger-soft);
    border-color: var(--pnkx-danger);
    color: var(--pnkx-danger);
}

.ac-section-select {
    width: 100%;
    justify-content: flex-start;
    min-height: 44px;
}

/* Main single card */
.ac-card {
    flex: 1 1 0;
    min-height: 0;
    min-width: 0;
    display: flex;
    flex-direction: column;
    border: 1px solid var(--pnkx-border);
    border-radius: 10px;
    background: var(--pnkx-bg);
    overflow: hidden;
}

.ac-card__head {
    flex: none;
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 8px;
    min-height: 44px;
    padding: 6px 14px;
    border-bottom: 1px solid var(--pnkx-border);
    background: var(--pnkx-surface);
}

.ac-card__title {
    display: flex;
    align-items: center;
    gap: 8px;
}
.ac-card__title h3 {
    margin: 0;
    font-size: 15px;
    font-weight: 650;
    color: var(--pnkx-text);
}

.ac-card__body {
    flex: 1 1 0;
    min-height: 0;
    overflow-y: auto;
    overflow-x: hidden;
    overscroll-behavior: contain;
    padding: 10px 14px;
}

.ac-card__footer {
    flex: none;
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 12px;
    min-height: 44px;
    padding: 4px 14px;
    border-top: 1px solid var(--pnkx-border);
    background: var(--pnkx-surface);
}

.ac-link-btn {
    border: 0;
    background: transparent;
    color: var(--pnkx-primary);
    font: inherit;
    font-size: 13px;
    font-weight: 600;
    min-height: 36px;
    padding: 0 4px;
    cursor: pointer;
}
.ac-link-btn:hover {
    text-decoration: underline;
}

.ac-error {
    flex: none;
    margin: 8px 14px 0;
}

.ac-dot {
    width: 8px;
    height: 8px;
    border-radius: 50%;
    flex: none;
}
.ac-dot--danger { background: var(--pnkx-danger); }
.ac-dot--warning { background: var(--pnkx-warning); }
.ac-dot--success { background: var(--pnkx-success); }
.ac-dot--primary { background: var(--pnkx-primary); }
.ac-dot--info { background: var(--pnkx-info); }
.ac-dot--commemoration { background: var(--pnkx-primary); }

.ac-count {
    min-width: 20px;
    padding: 0 6px;
    font-size: 12px;
    line-height: 18px;
    color: var(--pnkx-text-secondary);
    text-align: center;
    background: var(--pnkx-surface-muted);
    border-radius: 999px;
}
.ac-count--danger {
    color: var(--pnkx-text-inverse);
    background: var(--pnkx-danger);
}

.ac-item {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 12px;
    padding: 10px 12px;
    margin-bottom: 8px;
    background: var(--pnkx-surface);
    border: 1px solid var(--pnkx-border);
    border-radius: 10px;
}
.ac-item:last-child {
    margin-bottom: 0;
}
.ac-item--overdue {
    background: var(--pnkx-danger-soft);
    border-color: var(--pnkx-danger);
}
.ac-item--overdue .ac-item__title {
    color: var(--pnkx-danger);
}
.ac-item--warning {
    background: var(--pnkx-warning-soft);
    border-color: var(--pnkx-warning);
}

.ac-item__main {
    min-width: 0;
    flex: 1;
}
.ac-item__title {
    font-size: 14px;
    font-weight: 600;
    color: var(--pnkx-text);
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
}
.ac-item__meta {
    display: flex;
    align-items: center;
    gap: 6px;
    margin-top: 4px;
    flex-wrap: wrap;
}
.ac-item__actions {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    justify-content: flex-end;
    gap: 4px;
}

.ac-chip {
    padding: 1px 8px;
    font-size: 12px;
    border-radius: 999px;
}
.ac-chip--plain { color: var(--pnkx-text-secondary); background: var(--pnkx-surface-muted); }
.ac-chip--danger { color: var(--pnkx-danger); background: var(--pnkx-danger-soft); }
.ac-chip--warning { color: var(--pnkx-warning); background: var(--pnkx-warning-soft); }
.ac-chip--primary { color: var(--pnkx-primary); background: var(--pnkx-primary-soft); }
.ac-chip--commemoration { color: var(--pnkx-primary); background: var(--pnkx-primary-soft); }

.ac-tag {
    padding: 1px 8px;
    font-size: 12px;
    border-radius: 4px;
}
.ac-tag--danger { color: var(--pnkx-text-inverse); background: var(--pnkx-danger); }
.ac-tag--primary { color: var(--pnkx-primary); background: var(--pnkx-primary-soft); }
.ac-tag--info { color: var(--pnkx-text-secondary); background: var(--pnkx-surface-muted); }

.ac-empty,
.loading-note {
    margin: 0;
    padding: 20px 0;
    text-align: center;
    font-size: 13px;
    color: var(--pnkx-text-secondary);
}

.ac-pins-dialog-body,
.ac-extra-dialog-body {
    max-height: 60vh;
    overflow-y: auto;
}
.ac-pins-checkboxes {
    display: grid;
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 10px;
}
.ac-pins-error {
    margin-top: 12px;
}
.ac-pins-hint {
    margin: 12px 0 0;
    font-size: 12px;
    color: var(--pnkx-text-secondary);
}
</style>
