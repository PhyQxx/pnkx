<template>
    <section class="action-center">
        <div class="ac-header">
            <div class="ac-header__left">
                <h2 class="ac-title">今天要处理</h2>
                <p class="ac-subtitle">{{ todayLabel }}</p>
            </div>
            <div class="ac-header__summary">
                <span v-if="summary.overdue" class="ac-chip ac-chip--danger">逾期 {{ summary.overdue }}</span>
                <span v-if="summary.todos" class="ac-chip ac-chip--primary">待办 {{ summary.todos }}</span>
                <span v-if="summary.failures" class="ac-chip ac-chip--warning">出账失败 {{ summary.failures }}</span>
                <span v-if="summary.reminders" class="ac-chip ac-chip--plain">提醒 {{ summary.reminders }}</span>
                <span v-if="summary.commemorations" class="ac-chip ac-chip--commemoration">纪念日 {{ summary.commemorations }}</span>
                <el-button circle size="small" :loading="loading" @click="load">
                    <el-icon><Refresh /></el-icon>
                </el-button>
            </div>
        </div>

        <div class="ac-toolbar">
            <el-select v-model="space" class="ac-space" @change="changeSpace"
                ><el-option label="私人空间" value="personal" /><el-option
                    v-for="g in spaces"
                    :key="g.id"
                    :label="g.group_name"
                    :value="String(g.id)"
            /></el-select>
            <div class="ac-pins">
                <button v-for="key in visiblePins" :key="key" class="ac-pin" :data-workbench-trigger="'center-pin-' + key" @click="go(key)">{{ entryLabels[key] }}</button>
                <el-button link :disabled="!preferencesReady || savingPins" @click="editPins">管理</el-button>
            </div>
        </div>
        <div v-if="editing" class="ac-pins-editor">
            <el-checkbox-group v-model="draftPinned" :max="6" :disabled="savingPins"
                ><el-checkbox v-for="(label, key) in entryLabels" :key="key" :label="key">{{
                    label
                }}</el-checkbox></el-checkbox-group
            ><el-alert v-if="pinsError" :title="pinsError" type="error" :closable="false" /><el-button
                :loading="savingPins"
                @click="savePinned"
                >保存顺序</el-button
            ><el-button :disabled="savingPins" @click="editing = false">取消</el-button
            ><small>按勾选顺序排列，保存后生效</small>
        </div>

        <el-alert v-if="error" :title="error" type="error" :closable="false" class="ac-error" />
        <p v-if="loading" class="loading-note" role="status">正在加载当前空间，稍候即可处理事项…</p>

        <!-- 必须处理：逾期待办与出账失败置顶，没有内容时整层隐藏 -->
        <div v-if="overdueTodos.length || (data.generationFailures || []).length" class="ac-layer ac-layer--urgent">
            <div class="ac-layer__head">
                <span class="ac-layer__title">必须处理</span>
                <span class="ac-count ac-count--danger">{{ overdueTodos.length + (data.generationFailures || []).length }}</span>
            </div>
            <div v-for="(todo, index) in overdueTodos" :key="todo.id" class="ac-item ac-item--overdue" :style="{ '--i': index }">
                <div class="ac-item__main">
                    <div class="ac-item__title">{{ todo.content }}</div>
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
                    >完成</el-button
                >
            </div>
            <feature-gate feature="chargeInstanceV2"
                ><div v-for="(f, index) in data.generationFailures || []" :key="'failure' + f.id" class="ac-item ac-item--warning" :style="{ '--i': overdueTodos.length + index }">
                    <div class="ac-item__main">
                        <div class="ac-item__title">{{ f.source_name }} · {{ f.due_date }}</div>
                        <div class="ac-item__meta">
                            <span class="ac-chip ac-chip--plain">已尝试 {{ f.attempt_count }} 次</span>
                            <span class="ac-chip ac-chip--plain">下次不早于 {{ shortTime(f.next_retry_at) || '下一轮调度' }}</span>
                        </div>
                    </div>
                    <div>
                        <el-button size="small" round :disabled="busyItems['charge:' + f.id]" @click="retryCharge(f, 'retry')">重试</el-button
                        ><el-button link size="small" :disabled="busyItems['charge:' + f.id]" @click="retryCharge(f, 'dismiss')"
                            >忽略</el-button
                        >
                    </div>
                </div></feature-gate
            >
        </div>

        <div class="ac-section ac-section--primary">
            <div class="ac-section__head">
                <span class="ac-dot ac-dot--primary"></span>
                <span class="ac-section__title">到期待办</span>
                <span v-if="data.todoCount != null" class="ac-count">{{ upcomingTodos.length }}</span>
                <el-button v-if="canOpen('todo')" link type="primary" data-workbench-trigger="center-todo" @click="go('todo')">查看待办</el-button>
            </div>
            <div
                v-for="(todo, index) in expanded ? upcomingTodos : upcomingTodos.slice(0, 5)"
                :key="todo.id"
                class="ac-item"
                :style="{ '--i': index }"
            >
                <div class="ac-item__main">
                    <div class="ac-item__title">{{ todo.content }}</div>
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
                    >完成</el-button
                >
            </div>
            <p v-if="!loading && !error && !upcomingTodos.length" class="ac-empty" role="status">
                {{ overdueTodos.length ? '当前页的逾期待办已列在上方“必须处理”中' : '当前页暂无到期待办' }}
            </p>
            <el-button v-if="data.todoCount > 5" link type="primary" @click="expanded = !expanded">{{
                expanded ? '收起' : '查看全部'
            }}</el-button
            ><el-pagination
                v-if="expanded && data.todoCount > 20"
                v-model:current-page="page"
                :page-size="20"
                :total="data.todoCount"
                layout="prev,pager,next"
                @current-change="load"
            />
        </div>

        <div class="ac-section ac-section--success">
            <div class="ac-section__head">
                <span class="ac-dot ac-dot--success"></span>
                <span class="ac-section__title">今日餐饮</span>
                <span v-if="(data.meals || []).length" class="ac-count">{{ data.meals.length }}</span>
                <el-button v-if="canOpen('meal')" link type="primary" data-workbench-trigger="center-meal" @click="go('meal')">查看餐饮计划</el-button>
            </div>
            <p v-if="!loading && !error && !(data.meals || []).length" class="ac-empty" role="status">今天暂无餐饮计划</p>
            <div v-for="m in data.meals || []" :key="m.id" class="ac-item">
                <div class="ac-item__main">
                    <div class="ac-item__title">{{ m.title }}</div>
                    <div class="ac-item__meta"><span class="ac-chip ac-chip--plain">{{ m.servings }} 份</span></div>
                </div>
                <el-button v-if="canOpen('meal')" link type="primary" data-workbench-trigger="center-plan" @click="go('meal')">查看计划</el-button>
            </div>
        </div>

        <div v-if="(data.commemorations || []).length" class="ac-section ac-section--commemoration">
            <div class="ac-section__head">
                <span class="ac-dot ac-dot--commemoration"></span>
                <span class="ac-section__title">未来30天纪念日准备</span>
                <span class="ac-count">{{ data.commemorations.length }}</span>
            </div>
            <commemoration-preparations :items="data.commemorations" :can-edit="data.canEdit" @changed="load" />
        </div>

        <feature-gate feature="reminderEventV2"
            ><div v-if="space === 'personal'" class="ac-section ac-section--info">
                <div class="ac-section__head">
                    <span class="ac-dot ac-dot--info"></span>
                    <span class="ac-section__title">提醒事项</span>
                    <span v-if="activeReminders.length" class="ac-count">{{ activeReminders.length }}</span>
                </div>
                <div v-for="event in activeReminders.slice(0, 5)" :key="event.id" class="ac-item">
                    <div class="ac-item__main">
                        <div class="ac-item__title">{{ event.title }}</div>
                        <div class="ac-item__meta">
                            <span class="ac-tag" :class="event.state === 'open' ? 'ac-tag--primary' : 'ac-tag--info'">{{
                                states[event.state] || event.state
                            }}</span>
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
                            >标记已读</el-button
                        ><template v-if="['open', 'snoozed'].includes(event.state)"
                            ><el-button link size="small" :disabled="busyItems['reminder:' + event.id]" @click="act(event, 'snooze')"
                                >一小时后提醒</el-button
                            ><el-button link size="small" :disabled="busyItems['reminder:' + event.id]" @click="act(event, 'dismiss')"
                                >忽略本次</el-button
                            ></template
                        >
                    </div>
                </div>
            </div></feature-gate
        >

        <el-collapse v-if="space === 'personal'" v-model="openPanels" class="ac-collapse"
            ><el-collapse-item title="周期账单：待确认与历史" name="charges"
                ><feature-gate feature="chargeInstanceV2"><charge-instances v-if="openPanels.includes('charges')" /></feature-gate></el-collapse-item
            ><el-collapse-item title="AI 与报告操作计划" name="plans"
                ><feature-gate feature="operationPlanV2"><operation-plans v-if="openPanels.includes('plans')" /></feature-gate></el-collapse-item
        ></el-collapse>
        <el-dialog :model-value="!!shoppingTodo" title="采购清单" width="min(600px, 94vw)" append-to-body @close="shoppingTodo=null">
            <todo-shopping v-if="shoppingTodo" :todo-id="shoppingTodo.id" :completed="!!shoppingTodo.status" @completed="shoppingTodo=null; load()" />
        </el-dialog>
    </section>
</template>
<script setup>
import { ref, computed, onMounted, onBeforeUnmount } from 'vue';
import { createLatestLoader, parsePinned } from '../utils/actionCenterState';
import { useRouter } from 'vue-router';
import { createActionMutations } from '../utils/actionCenterMutations';
import { Refresh } from '@element-plus/icons-vue';
import request, { isForbidden } from '@/utils/request';
import TodoShopping from '@/components/TodoShopping.vue';
import ChargeInstances from '@/components/ChargeInstances.vue';
import OperationPlans from '@/components/OperationPlans.vue';
import CommemorationPreparations from '@/components/CommemorationPreparations.vue';
const props = defineProps({ authorizedEntries: Object });
const emit = defineEmits(['navigate', 'forbidden']);
const openPanels = ref([]);
const shoppingTodo = ref(null);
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
// 快捷入口定位标识：viewPath（后端菜单组件标识，不受菜单改名/换路径影响）优先，
// 其次按菜单名匹配。按优先级逐个查找——桌面端注册了移动端 /m 同名路由，
// 且动态菜单路由注册在后，直接 find(title) 会误中移动路由再被守卫弹到 404。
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
function changeSpace() {
    mutations.contextChanged();
    data.value = {};
    page.value = 1;
    expanded.value = false;
    load();
}
function editPins() {
    if (savingPins.value || !preferencesReady.value) return;
    draftPinned.value = [...visiblePins.value];
    pinsError.value = '';
    editing.value = !editing.value;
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
const summary = computed(() => ({
    overdue: overdueTodos.value.length,
    todos: data.value.todoCount || 0,
    failures: (data.value.generationFailures || []).length,
    reminders: activeReminders.value.length,
    commemorations: (data.value.commemorations || []).length
}));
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
        if (data.value.partialErrors?.length) error.value = '部分内容暂时无法加载，请刷新重试';
    },
    onError: (failure) => {
        if (isForbidden(failure)) emit('forbidden');
        error.value = '行动中心加载失败，请刷新重试';
    },
    onSettled: () => {
        loading.value = false;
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
onMounted(async () => {
    load();
    const results = await Promise.allSettled([
        request({ url: '/life/action-center/spaces' }),
        request({ url: '/life/action-center/preferences' })
    ]);
    if (results[0].status === 'fulfilled') spaces.value = results[0].value.data || [];
    if (results[1].status === 'fulfilled') {
        pinned.value = parsePinned(results[1].value.data?.entries_json, allEntryLabels);
        prefRevision.value = results[1].value.data?.revision || 0;
    }
    preferencesReady.value = true;
});
</script>
<style scoped>
.action-center {
    margin-bottom: 20px;
    padding: 20px;
    background: var(--el-bg-color);
    border: 1px solid var(--el-border-color-lighter);
    border-radius: 14px;
    animation: ac-rise 0.3s ease both;
}
.ac-header {
    display: flex;
    align-items: flex-start;
    justify-content: space-between;
    gap: 16px;
    margin-bottom: 14px;
}
.ac-title {
    margin: 0;
    font-size: 20px;
    font-weight: 700;
}
.ac-subtitle {
    margin: 4px 0 0;
    font-size: 13px;
    color: var(--el-text-color-secondary);
}
.ac-header__summary {
    display: flex;
    align-items: center;
    gap: 8px;
    flex-wrap: wrap;
    justify-content: flex-end;
}
.ac-toolbar {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 12px;
    flex-wrap: wrap;
    margin-bottom: 12px;
}
.ac-space {
    width: 180px;
}
.ac-pins {
    display: flex;
    align-items: center;
    gap: 8px;
    flex-wrap: wrap;
}
.ac-pin {
    padding: 6px 14px;
    font-size: 13px;
    color: var(--el-color-primary);
    background: var(--el-color-primary-light-9);
    border: none;
    border-radius: 999px;
    cursor: pointer;
    transition: transform 0.15s ease, box-shadow 0.15s ease;
}
.ac-pin:hover {
    transform: translateY(-1px);
    box-shadow: var(--el-box-shadow-light);
}
.ac-pins-editor {
    padding: 12px;
    margin-bottom: 12px;
    background: var(--el-fill-color-lighter);
    border-radius: 10px;
}
.ac-error {
    margin-bottom: 12px;
}
/* 必须处理层：浅红底突出，无内容时整层隐藏 */
.ac-layer--urgent {
    padding: 14px;
    margin-bottom: 12px;
    background: var(--el-color-danger-light-9);
    border: 1px solid var(--el-color-danger-light-7);
    border-radius: 12px;
    animation: ac-layer-in 0.3s ease both;
}
.ac-layer__head {
    display: flex;
    align-items: center;
    gap: 8px;
    margin-bottom: 8px;
}
.ac-layer__title {
    font-size: 15px;
    font-weight: 700;
    color: var(--el-color-danger);
}
.ac-section {
    padding: 14px 0 6px;
    border-top: 1px solid var(--el-border-color-lighter);
}
.ac-section__head {
    display: flex;
    align-items: center;
    gap: 8px;
    margin-bottom: 8px;
}
.ac-section__title {
    font-size: 15px;
    font-weight: 600;
}
.ac-dot {
    width: 8px;
    height: 8px;
    border-radius: 50%;
}
.ac-dot--danger {
    background: var(--el-color-danger);
}
.ac-dot--warning {
    background: var(--el-color-warning);
}
.ac-dot--success {
    background: var(--el-color-success);
}
.ac-dot--primary {
    background: var(--el-color-primary);
}
.ac-dot--info {
    background: var(--el-text-color-secondary);
}
.ac-dot--commemoration {
    background: #9a6bff;
}
.ac-count {
    min-width: 20px;
    padding: 0 6px;
    font-size: 12px;
    line-height: 18px;
    color: var(--el-text-color-secondary);
    text-align: center;
    background: var(--el-fill-color);
    border-radius: 999px;
}
.ac-count--danger {
    color: #fff;
    background: var(--el-color-danger);
}
.ac-item {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 12px;
    padding: 10px 12px;
    margin-bottom: 8px;
    background: var(--el-bg-color);
    border: 1px solid transparent;
    border-radius: 10px;
    transition: border-color 0.15s ease, box-shadow 0.15s ease, transform 0.15s ease;
    animation: ac-item-in 0.25s ease both;
    animation-delay: calc(var(--i, 0) * 30ms);
}
.ac-item:hover {
    border-color: var(--el-color-primary-light-7);
    box-shadow: var(--el-box-shadow-light);
    transform: translateY(-1px);
}
.ac-item--overdue {
    background: var(--el-color-danger-light-9);
}
.ac-item--overdue .ac-item__title {
    color: var(--el-color-danger);
}
.ac-item--warning {
    background: var(--el-color-warning-light-9);
}
.ac-item__main {
    min-width: 0;
    flex: 1;
}
.ac-item__title {
    font-size: 14px;
    font-weight: 500;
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
    gap: 2px;
}
.ac-chip {
    padding: 1px 8px;
    font-size: 12px;
    border-radius: 999px;
}
.ac-chip--plain {
    color: var(--el-text-color-secondary);
    background: var(--el-fill-color);
}
.ac-chip--danger {
    color: var(--el-color-danger);
    background: var(--el-color-danger-light-9);
}
.ac-chip--warning {
    color: var(--el-color-warning);
    background: var(--el-color-warning-light-9);
}
.ac-chip--primary {
    color: var(--el-color-primary);
    background: var(--el-color-primary-light-9);
}
.ac-chip--commemoration {
    color: #9a6bff;
    background: #f1ebff;
}
.ac-tag {
    padding: 1px 8px;
    font-size: 12px;
    border-radius: 4px;
}
.ac-tag--danger {
    color: #fff;
    background: var(--el-color-danger);
}
.ac-tag--primary {
    color: var(--el-color-primary);
    background: var(--el-color-primary-light-9);
}
.ac-tag--info {
    color: var(--el-text-color-secondary);
    background: var(--el-fill-color);
}
.ac-collapse {
    border-top: 1px solid var(--el-border-color-lighter);
}
.ac-empty {
    margin: 8px 0 14px;
    font-size: 13px;
    color: var(--el-text-color-secondary);
}
.loading-note {
    color: var(--el-text-color-secondary);
}
@keyframes ac-rise {
    from {
        opacity: 0;
        transform: translateY(12px);
    }
    to {
        opacity: 1;
        transform: none;
    }
}
@keyframes ac-layer-in {
    from {
        opacity: 0;
        transform: translateY(8px) scale(0.99);
    }
    to {
        opacity: 1;
        transform: none;
    }
}
@keyframes ac-item-in {
    from {
        opacity: 0;
        transform: translateY(6px);
    }
    to {
        opacity: 1;
        transform: none;
    }
}
</style>
