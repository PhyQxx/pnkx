<!--
 * @File: index
 * @Author: PHY
 * @Date: 2026/07/04
 * @Description: 家庭日历 - 聚合待办/纪念日/经期/记账
-->
<template>
    <div class="calendar-container">
        <!-- Today Cockpit 今日概览 -->
        <div class="cockpit-strip">
            <div class="cockpit-item todo-item" v-if="cockpit.todoCount > 0">
                <span class="cockpit-badge cockpit-badge--todo">待办</span>
                <span class="cockpit-text"><strong>{{ cockpit.todoCount }}</strong> 条待办到期</span>
                <el-tag v-if="hasOverdue" type="danger" size="small">有逾期</el-tag>
            </div>
            <div class="cockpit-item" v-if="cockpit.nextCommemoration">
                <span class="cockpit-badge cockpit-badge--commemoration">纪念日</span>
                <span class="cockpit-text">{{ cockpit.nextCommemoration.name }} 还有
                    <strong>{{ cockpit.nextCommemoration.daysLeft }}</strong> 天</span>
            </div>
            <div class="cockpit-item" v-if="!cockpit.todoCount && !cockpit.nextCommemoration && !cockpitLoading">
                <span class="cockpit-badge cockpit-badge--ok">今日</span>
                <span class="cockpit-text">今天没有待办和纪念日</span>
            </div>
            <div class="cockpit-spacer" />
            <div class="view-switcher">
                <el-radio-group v-model="viewMode" size="small">
                    <el-radio-button value="month">月视图</el-radio-button>
                    <el-radio-button value="week">周视图</el-radio-button>
                    <el-radio-button value="agenda">日程流</el-radio-button>
                </el-radio-group>
                <el-button-group v-if="viewMode === 'week'" size="small">
                    <el-button @click="shiftWeek(-1)">上一周</el-button>
                    <el-button @click="shiftWeek(0)">本周</el-button>
                    <el-button @click="shiftWeek(1)">下一周</el-button>
                </el-button-group>
                <el-button-group v-if="effectiveView === 'agenda'" size="small">
                    <el-button @click="shiftMonth(-1)">上月</el-button>
                    <el-button @click="goToday">今天</el-button>
                    <el-button @click="shiftMonth(1)">下月</el-button>
                </el-button-group>
            </div>
        </div>

        <!-- 失败态：保留已选年月并支持原地重试 -->
        <div v-if="loadError" class="pnkx-state-panel pnkx-state-panel--error calendar-error-bar" role="alert">
            <p class="pnkx-state-panel__title">家庭日历数据加载失败</p>
            <p class="pnkx-state-panel__desc">{{ loadError }}（当前月份 {{ currentMonthLabel }} 已保留）</p>
            <div class="pnkx-state-panel__actions">
                <el-button type="primary" size="small" @click="loadMonthEvents">重试加载</el-button>
            </div>
        </div>

        <!-- 日历主体 -->
        <div v-loading="loading" class="calendar-main">
            <!-- 768px 窄屏或主动切换：单列日程流（无 7 列挤压） -->
            <div v-if="effectiveView === 'agenda'" class="agenda-stream">
                <div class="agenda-header">
                    <span class="agenda-month">{{ currentMonthLabel }} · 日程流</span>
                    <span class="agenda-count">共 {{ monthAgendaDays.length }} 天有安排</span>
                </div>
                <div v-if="monthAgendaDays.length === 0 && !loading" class="pnkx-state-panel agenda-empty">
                    <p class="pnkx-state-panel__title">本月暂无家庭日程</p>
                    <p class="pnkx-state-panel__desc">今天（{{ todayStr }}）已高亮定位，可前往待办或餐饮计划添加安排。</p>
                </div>
                <div v-else class="agenda-list">
                    <div
                        v-for="group in monthAgendaDays"
                        :key="group.day"
                        class="agenda-day"
                        :class="{ 'is-today': isToday(group.day) }"
                    >
                        <div class="agenda-day__head">
                            <span class="agenda-day__date">{{ group.day }}</span>
                            <el-tag v-if="isToday(group.day)" size="small" type="primary" effect="light">今天</el-tag>
                            <span class="agenda-day__count">{{ group.items.length }} 项</span>
                        </div>
                        <div class="agenda-day__items">
                            <div
                                v-for="(ev, idx) in group.items"
                                :key="idx"
                                class="event-dot event-dot--agenda"
                                :class="'event-' + (ev.color || ev.sourceType || 'todo')"
                                @click="handleEventClick(ev)"
                            >
                                <span class="event-kind">{{ sourceLabel(ev.color || ev.sourceType) }}</span>
                                <span class="event-title">{{ ev.title }}</span>
                            </div>
                        </div>
                    </div>
                </div>
            </div>

            <!-- 月视图（el-calendar） -->
            <el-calendar v-else-if="effectiveView === 'month'" v-model="currentDate">
                <template #date-cell="{ data }">
                    <div class="day-cell" :class="{ 'is-today': data.type === 'current-month' && isToday(data.day) }">
                        <div class="day-cell__head">
                            <span class="day-number">{{ data.day.slice(8) }}</span>
                            <span v-if="data.type === 'current-month' && isToday(data.day)" class="today-pill">今</span>
                        </div>
                        <div class="day-events">
                            <div v-for="(ev, i) in getEventsByDate(data.day)"
                                 :key="i"
                                 class="event-dot"
                                 :class="'event-' + (ev.color || ev.sourceType || 'todo')"
                                 :title="sourceLabel(ev.color || ev.sourceType) + ' · ' + ev.title"
                                 @click="handleEventClick(ev)">
                                <span class="event-title">{{ ev.title }}</span>
                            </div>
                            <div v-if="(eventsByDate[data.day.substring(0, 10)] || []).length > 3"
                                 class="event-more">
                                +{{ (eventsByDate[data.day.substring(0, 10)] || []).length - 3 }} 条
                            </div>
                        </div>
                    </div>
                </template>
            </el-calendar>

            <!-- 周视图（CSS Grid 等分 7 列） -->
            <div v-else class="week-view">
                <div class="week-grid week-header">
                    <div v-for="(d, i) in weekDays" :key="'h'+i"
                         class="week-header-cell"
                         :class="{ 'is-today': isToday(d.full) }">
                        <span class="week-weekday">{{ weekdayLabels[i] }}</span>
                        <span class="week-date">{{ d.label }}</span>
                    </div>
                </div>
                <div class="week-grid week-body">
                    <div v-for="(d, i) in weekDays" :key="'b'+i"
                         class="week-day-cell"
                         :class="{ 'is-today': isToday(d.full) }">
                        <div v-for="(ev, j) in getEventsByDate(d.full)" :key="j"
                             class="event-dot"
                             :class="'event-' + (ev.color || ev.sourceType || 'todo')"
                             :title="ev.title"
                             @click="handleEventClick(ev)">
                            <span class="event-title">{{ ev.title }}</span>
                        </div>
                        <div v-if="getEventsByDate(d.full).length === 0" class="week-empty">—</div>
                    </div>
                </div>
            </div>
        </div>

        <!-- 语义色 + 文字图例（不单靠颜色区分） -->
        <div class="legend" role="list" aria-label="日历事件类别图例">
            <span class="legend-item" role="listitem"><span class="legend-dot event-todo"></span>待办</span>
            <span class="legend-item" role="listitem"><span class="legend-dot event-commemoration"></span>纪念日</span>
            <span class="legend-item" role="listitem"><span class="legend-dot event-menstruation"></span>经期/健康</span>
            <span class="legend-item" role="listitem"><span class="legend-dot event-bookkeeping"></span>记账</span>
            <span class="legend-item" role="listitem"><span class="legend-dot event-meal_plan"></span>餐饮/采购</span>
            <span class="legend-item" role="listitem"><span class="legend-dot event-life_report"></span>生活报告</span>
        </div>
    </div>
</template>

<script>
import {getMonthEvents, getCockpit} from '@/api/px/life/calendar'
import { useNarrowScreen } from '@/composables/useNarrowScreen'

const SOURCE_LABELS = {
    todo: '待办',
    commemoration: '纪念日',
    menstruation: '经期',
    bookkeeping: '记账',
    meal_plan: '餐饮',
    shopping_plan: '采购',
    life_report: '周报'
}

export default {
    name: 'FamilyCalendar',
    setup() {
        const { isNarrow } = useNarrowScreen(992)
        return { isNarrow }
    },
    data() {
        return {
            currentDate: new Date(),
            viewMode: 'month',
            weekOffset: 0,
            loading: false,
            loadError: '',
            cockpitLoading: false,
            events: [],
            cockpit: {},
            eventsByDate: {},
            weekdayLabels: ['周一', '周二', '周三', '周四', '周五', '周六', '周日']
        }
    },
    computed: {
        effectiveView() {
            if (this.isNarrow && this.viewMode === 'month') return 'agenda'
            return this.viewMode
        },
        todayStr() {
            return this.formatDate(new Date())
        },
        currentMonthLabel() {
            const d = new Date(this.currentDate)
            return `${d.getFullYear()} 年 ${d.getMonth() + 1} 月`
        },
        hasOverdue() {
            return (this.cockpit.todayTodos || []).some(t => t.overdue)
        },
        monthAgendaDays() {
            const d = new Date(this.currentDate)
            const prefix = `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`
            const keys = Object.keys(this.eventsByDate)
                .filter(k => k.startsWith(prefix))
                .sort()
            return keys.map(day => ({ day, items: this.eventsByDate[day] || [] }))
        },
        weekDays() {
            const base = new Date(this.currentDate)
            const day = base.getDay() || 7
            const monday = new Date(base)
            monday.setDate(base.getDate() - day + 1 + this.weekOffset * 7)
            const days = []
            for (let i = 0; i < 7; i++) {
                const d = new Date(monday)
                d.setDate(monday.getDate() + i)
                days.push({
                    full: this.formatDate(d),
                    label: `${d.getMonth() + 1}/${d.getDate()}`
                })
            }
            return days
        }
    },
    watch: {
        currentDate() {
            this.loadMonthEvents()
        }
    },
    mounted() {
        this.loadMonthEvents()
        this.loadCockpit()
    },
    methods: {
        sourceLabel(type) {
            return SOURCE_LABELS[type] || '日程'
        },
        shiftMonth(offset) {
            const d = new Date(this.currentDate)
            d.setMonth(d.getMonth() + offset, 1)
            this.currentDate = d
        },
        goToday() {
            this.currentDate = new Date()
        },
        loadMonthEvents() {
            const d = new Date(this.currentDate)
            const year = d.getFullYear()
            const month = d.getMonth()
            const startDate = new Date(year, month - 1, 15)
            const endDate = new Date(year, month + 2, 0)
            const sd = this.formatDate(startDate)
            const ed = this.formatDate(endDate)
            this.loading = true
            this.loadError = ''
            getMonthEvents(sd, ed).then(res => {
                this.events = res.data || []
                this.buildIndex()
            }).catch(() => {
                this.loadError = '网络异常，暂未能刷新日程数据'
            }).finally(() => {
                this.loading = false
            })
        },
        buildIndex() {
            const map = {}
            for (const ev of this.events) {
                const day = ev.date
                if (!day) continue
                const key = day.substring(0, 10)
                if (!map[key]) map[key] = []
                map[key].push(ev)
            }
            this.eventsByDate = map
        },
        getEventsByDate(day) {
            const key = day.substring(0, 10)
            return (this.eventsByDate[key] || []).slice(0, 3)
        },
        loadCockpit() {
            this.cockpitLoading = true
            getCockpit().then(res => {
                this.cockpit = res.data || {}
            }).catch(() => {
                this.cockpit = {}
            }).finally(() => {
                this.cockpitLoading = false
            })
        },
        handleEventClick(ev) {
            if (ev.sourceType === 'life_report') {
                this.$router.push({path: '/mytool/lifeManager', query: {tab: 'report', historyId: ev.sourceId}}).catch(() => {})
                return
            }
            if (ev.route) {
                const queryKey = ev.sourceType === 'bookkeeping' ? 'recordId' : 'id'
                this.$router.push({path: ev.route, query: {[queryKey]: ev.sourceId}}).catch(() => {})
            }
        },
        shiftWeek(offset) {
            if (offset === 0) {
                this.weekOffset = 0
            } else {
                this.weekOffset += offset
            }
        },
        isToday(dayStr) {
            return dayStr === this.todayStr
        },
        formatDate(date) {
            const y = date.getFullYear()
            const m = String(date.getMonth() + 1).padStart(2, '0')
            const d = String(date.getDate()).padStart(2, '0')
            return `${y}-${m}-${d}`
        }
    }
}
</script>

<style lang="scss" scoped>
.calendar-container {
    padding: 8px 4px 16px;
    display: flex;
    flex-direction: column;
    gap: 12px;
}

.cockpit-strip {
    display: flex;
    align-items: center;
    gap: 14px;
    padding: 12px 16px;
    background: var(--pnkx-surface-muted);
    border: 1px solid var(--pnkx-border);
    border-radius: var(--pnkx-radius-lg);
    flex-wrap: wrap;

    .cockpit-item {
        display: flex;
        align-items: center;
        gap: 8px;
        font-size: 13px;
        color: var(--pnkx-text);

        strong {
            color: var(--pnkx-primary);
            font-weight: 700;
            font-variant-numeric: tabular-nums;
        }
    }

    .cockpit-spacer {
        flex: 1;
    }
}

.cockpit-badge {
    display: inline-flex;
    align-items: center;
    padding: 2px 8px;
    border-radius: 6px;
    font-size: 11px;
    font-weight: 600;

    &--todo { background: var(--pnkx-warning-soft); color: var(--pnkx-warning); }
    &--commemoration { background: var(--pnkx-success-soft); color: var(--pnkx-success); }
    &--ok { background: var(--pnkx-primary-soft); color: var(--pnkx-primary); }
}

.view-switcher {
    display: flex;
    align-items: center;
    gap: 8px;
    flex-wrap: wrap;
}

.calendar-error-bar {
    padding: 16px;
    text-align: left;
}

.calendar-main {
    :deep(.el-calendar) {
        background: var(--pnkx-surface);
        border: 1px solid var(--pnkx-border);
        border-radius: var(--pnkx-radius-lg);
        overflow: hidden;
    }

    :deep(.el-calendar-table .el-calendar-day) {
        height: auto;
        min-height: 86px;
        padding: 6px;
        vertical-align: top;
    }

    :deep(.el-calendar-table td.is-today .el-calendar-day) {
        background: var(--pnkx-primary-soft);
    }
}

.day-cell {
    min-height: 68px;

    &__head {
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 4px;
    }

    .day-number {
        font-size: 13px;
        font-weight: 600;
        color: var(--pnkx-text);
        font-variant-numeric: tabular-nums;
    }

    &.is-today .day-number {
        color: var(--pnkx-primary);
    }
}

.today-pill {
    font-size: 10px;
    font-weight: 600;
    padding: 0 5px;
    border-radius: 4px;
    background: var(--pnkx-primary);
    color: var(--pnkx-text-inverse);
}

.day-events {
    margin-top: 4px;
    display: flex;
    flex-direction: column;
    gap: 3px;
}

.event-dot {
    font-size: 11px;
    padding: 2px 6px;
    border-radius: 5px;
    cursor: pointer;
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
    display: flex;
    align-items: center;
    gap: 6px;
    transition: opacity 0.16s;

    &:hover {
        opacity: 0.86;
    }

    &--agenda {
        padding: 8px 10px;
        font-size: 13px;
        white-space: normal;
    }
}

.event-kind {
    font-size: 11px;
    font-weight: 600;
    flex-shrink: 0;
}

.event-title {
    font-size: inherit;
    line-height: 1.5;
    overflow: hidden;
    text-overflow: ellipsis;
}

/* 方向 C 语义来源色（亮暗对比度 >= 4.5:1） */
.event-todo {
    background: var(--pnkx-warning-soft);
    color: var(--pnkx-warning);
    border-left: 3px solid var(--pnkx-warning);
}

.event-commemoration {
    background: var(--pnkx-success-soft);
    color: var(--pnkx-success);
    border-left: 3px solid var(--pnkx-success);
}

.event-menstruation {
    background: var(--pnkx-danger-soft);
    color: var(--pnkx-danger);
    border-left: 3px solid var(--pnkx-danger);
}

.event-bookkeeping,
.event-life_report {
    background: var(--pnkx-primary-soft);
    color: var(--pnkx-primary);
    border-left: 3px solid var(--pnkx-primary);
}

.event-meal_plan,
.event-shopping_plan {
    background: var(--pnkx-success-soft);
    color: var(--pnkx-success);
    border-left: 3px solid var(--pnkx-success);
}

.event-more {
    font-size: 11px;
    color: var(--pnkx-text-secondary);
    padding-left: 4px;
}

/* 单列日程流（768px 自动启用，杜绝 7 列挤压） */
.agenda-stream {
    background: var(--pnkx-surface);
    border: 1px solid var(--pnkx-border);
    border-radius: var(--pnkx-radius-lg);
    padding: 14px;
}

.agenda-header {
    display: flex;
    align-items: center;
    justify-content: space-between;
    margin-bottom: 12px;
    padding-bottom: 10px;
    border-bottom: 1px solid var(--pnkx-border-soft);

    .agenda-month {
        font-size: 15px;
        font-weight: 600;
        color: var(--pnkx-text);
    }

    .agenda-count {
        font-size: 12px;
        color: var(--pnkx-text-secondary);
    }
}

.agenda-list {
    display: flex;
    flex-direction: column;
    gap: 10px;
}

.agenda-day {
    padding: 12px;
    border: 1px solid var(--pnkx-border);
    border-radius: var(--pnkx-radius-md);
    background: var(--pnkx-surface-muted);

    &.is-today {
        border-color: var(--pnkx-primary);
        background: var(--pnkx-primary-soft);
    }

    &__head {
        display: flex;
        align-items: center;
        gap: 8px;
        margin-bottom: 8px;
    }

    &__date {
        font-weight: 600;
        font-size: 13px;
        color: var(--pnkx-text);
        font-variant-numeric: tabular-nums;
    }

    &__count {
        margin-left: auto;
        font-size: 12px;
        color: var(--pnkx-text-secondary);
    }

    &__items {
        display: flex;
        flex-direction: column;
        gap: 6px;
    }
}

.legend {
    display: flex;
    flex-wrap: wrap;
    gap: 10px 16px;
    justify-content: center;
    font-size: 12px;
    color: var(--pnkx-text-secondary);
    padding-top: 4px;

    .legend-item {
        display: inline-flex;
        align-items: center;
        gap: 5px;
    }

    .legend-dot {
        width: 10px;
        height: 10px;
        border-radius: 3px;
        border-left-width: 0;
        display: inline-block;

        &.event-todo { background: var(--pnkx-warning); }
        &.event-commemoration { background: var(--pnkx-success); }
        &.event-menstruation { background: var(--pnkx-danger); }
        &.event-bookkeeping { background: var(--pnkx-primary); }
        &.event-meal_plan { background: var(--pnkx-success); }
        &.event-life_report { background: var(--pnkx-info); }
    }
}

.week-view {
    background: var(--pnkx-surface);
    border: 1px solid var(--pnkx-border);
    border-radius: var(--pnkx-radius-lg);
    overflow-x: auto;
}

.week-grid {
    display: grid;
    grid-template-columns: repeat(7, minmax(100px, 1fr));
}

.week-header {
    border-bottom: 1px solid var(--pnkx-border);

    .week-header-cell {
        text-align: center;
        padding: 10px 4px;
        background: var(--pnkx-surface-muted);

        &.is-today {
            background: var(--pnkx-primary-soft);
        }

        .week-weekday {
            display: block;
            font-weight: 600;
            font-size: 13px;
            color: var(--pnkx-text);
        }

        .week-date {
            display: block;
            font-size: 12px;
            color: var(--pnkx-text-secondary);
            margin-top: 2px;
            font-variant-numeric: tabular-nums;
        }
    }
}

.week-body {
    .week-day-cell {
        min-height: 260px;
        padding: 8px 6px;
        border-right: 1px solid var(--pnkx-border-soft);

        &:last-child {
            border-right: none;
        }

        &.is-today {
            background: var(--pnkx-primary-soft);
        }

        .week-empty {
            text-align: center;
            color: var(--pnkx-text-muted);
            padding-top: 32px;
        }

        .event-dot {
            margin-bottom: 6px;
        }
    }
}
</style>
