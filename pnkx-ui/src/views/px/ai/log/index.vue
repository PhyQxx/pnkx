<template>
    <div class="app-container ai-log-page pnkx-p1-page pnkx-table-layout">
        <div class="pnkx-page-toolbar">
            <el-button icon="DataAnalysis" size="small" @click="chartsOpen = true">统计图表</el-button>
            <el-button icon="Refresh" size="small" :loading="loading || statisticsLoading" @click="refreshAll">刷新数据</el-button>
        </div>

        <el-alert
            v-if="listError"
            :title="listError"
            type="error"
            show-icon
            :closable="false"
            class="pnkx-state-banner"
        >
            <template #default>
                <el-button size="small" type="primary" plain @click="refreshAll">重试加载</el-button>
            </template>
        </el-alert>

        <!-- 统计卡片 -->
        <el-row :gutter="18" class="metric-row">
            <el-col :span="8">
                <el-card v-loading="statisticsLoading" shadow="never" class="stat-card metric-card metric-card--calls">
                    <div class="stat-card__content">
                        <div class="stat-card__label">总调用次数</div>
                        <div class="stat-card__value">{{ statistics.totalCalls || 0 }}</div>
                    </div>
                    <el-icon class="stat-card__icon" :size="40"><DataAnalysis /></el-icon>
                </el-card>
            </el-col>
            <el-col :span="8">
                <el-card v-loading="statisticsLoading" shadow="never" class="stat-card metric-card metric-card--confidence">
                    <div class="stat-card__content">
                        <div class="stat-card__label">平均置信度</div>
                        <div class="stat-card__value">{{ formatConfidence(statistics.avgConfidence) }}</div>
                    </div>
                    <el-icon class="stat-card__icon" :size="40"><TrendCharts /></el-icon>
                </el-card>
            </el-col>
            <el-col :span="8">
                <el-card v-loading="statisticsLoading" shadow="never" class="stat-card metric-card metric-card--duration">
                    <div class="stat-card__content">
                        <div class="stat-card__label">平均响应时间</div>
                        <div class="stat-card__value">{{ formatDuration(statistics.avgDuration) }}</div>
                    </div>
                    <el-icon class="stat-card__icon" :size="40"><Timer /></el-icon>
                </el-card>
            </el-col>
        </el-row>

        <el-card shadow="never" class="panel-card pnkx-table-layout" body-class="pnkx-table-layout">
            <template #header><span>日志明细</span></template>

            <!-- 筛选表单 -->
            <el-form :model="queryParams" ref="queryForm" :inline="true" label-width="68px" class="filter-form">
                <el-form-item label="时间范围">
                    <el-date-picker
                        v-model="dateRange"
                        type="daterange"
                        range-separator="-"
                        start-placeholder="开始日期"
                        end-placeholder="结束日期"
                        value-format="YYYY-MM-DD"
                        @change="handleQuery"
                    />
                </el-form-item>
                <el-form-item label="意图" prop="intent">
                    <el-select v-model="queryParams.intent" placeholder="全部" clearable @change="handleQuery">
                        <el-option v-for="item in intentOptions" :key="item.value" :label="item.label" :value="item.value"/>
                    </el-select>
                </el-form-item>
                <el-form-item label="写操作" prop="writeStatus">
                    <el-select v-model="queryParams.writeStatus" placeholder="全部" clearable @change="handleQuery">
                        <el-option label="草稿" value="draft"/>
                        <el-option label="已确认" value="confirmed"/>
                        <el-option label="已取消" value="cancelled"/>
                        <el-option label="失败" value="failed"/>
                    </el-select>
                </el-form-item>
                <el-form-item class="filter-actions">
                    <el-button type="primary" icon="Search" @click="handleQuery">搜索</el-button>
                    <el-button icon="Refresh" @click="resetQuery">重置</el-button>
                </el-form-item>
            </el-form>

            <!-- 数据表格 -->
            <el-table ref="aiLogTableRef" v-loading="loading" :data="logList" height="100%" class="log-table pnkx-table-region">
                <el-table-column label="问题 / 摘要" prop="question" min-width="200" show-overflow-tooltip>
                    <template v-slot="scope">
                        <span>{{ scope.row.question || scope.row.requestSummary || '-' }}</span>
                    </template>
                </el-table-column>
                <el-table-column label="意图" prop="intent" width="110" align="center">
                    <template v-slot="scope">
                        <el-tag size="small" :type="getIntentTagType(scope.row.intent || scope.row.toolName)">{{ scope.row.intent || scope.row.toolName || '-' }}</el-tag>
                    </template>
                </el-table-column>
                <el-table-column v-if="!isNarrow" label="置信度" prop="confidence" width="90" align="center">
                    <template v-slot="scope">
                        <span :class="getConfidenceClass(scope.row.confidence)">{{ scope.row.confidence ?? '-' }}</span>
                    </template>
                </el-table-column>
                <el-table-column v-if="!isNarrow" label="模型" prop="modelKey" width="125" show-overflow-tooltip>
                    <template v-slot="scope">{{ scope.row.modelKey || scope.row.modelName || '-' }}</template>
                </el-table-column>
                <el-table-column label="耗时(ms)" prop="durationMs" width="92" align="center"/>
                <el-table-column label="写状态" prop="writeStatus" width="94" align="center">
                    <template v-slot="scope">
                        <el-tag v-if="scope.row.writeStatus && scope.row.writeStatus !== 'none'" size="small"
                                :type="getWriteStatusType(scope.row.writeStatus)">{{ scope.row.writeStatus }}
                        </el-tag>
                        <el-tag v-else-if="scope.row.status" size="small"
                                :type="scope.row.status === 'failed' ? 'danger' : 'success'">{{ scope.row.status }}
                        </el-tag>
                        <span v-else>-</span>
                    </template>
                </el-table-column>
                <el-table-column v-if="!isNarrow" label="时间" prop="createTime" width="160" align="center">
                    <template v-slot="scope">
                        <span>{{ parseTime(scope.row.createTime) }}</span>
                    </template>
                </el-table-column>
            </el-table>

            <pagination v-show="total > 0" :total="total" v-model:page="queryParams.pageNum"
                        v-model:limit="queryParams.pageSize" @pagination="getList"/>
        </el-card>

        <el-dialog v-model="chartsOpen" title="AI 调用统计" width="min(1080px, 92vw)" top="5vh"
                   body-class="pnkx-table-detail-body" append-to-body destroy-on-close>
            <el-row :gutter="18" class="chart-row">
                <el-col :sm="12" :xs="24">
                    <el-card v-loading="statisticsLoading" shadow="never" class="panel-card chart-panel">
                        <template #header><span>意图分布</span></template>
                        <pie-chart :data="intentDistributionData" title="意图分布"/>
                    </el-card>
                </el-col>
                <el-col :sm="12" :xs="24">
                    <el-card v-loading="statisticsLoading" shadow="never" class="panel-card chart-panel">
                        <template #header><span>每日调用趋势</span></template>
                        <line-chart :chartData="dailyTrendData" dataType="ai"/>
                    </el-card>
                </el-col>
            </el-row>
        </el-dialog>
    </div>
</template>

<script>
import {listAiLog, getAiLogStatistics} from '@/api/px/ai/log'
import PieChart from '@/views/dashboard/PieChart.vue'
import LineChart from '@/views/dashboard/LineChart.vue'
import {DataAnalysis, TrendCharts, Timer} from '@element-plus/icons-vue'
import {useNarrowScreen} from '@/composables/useNarrowScreen'

export default {
    name: 'AiLog',
    components: {PieChart, LineChart, DataAnalysis, TrendCharts, Timer},
    setup() {
        const { isNarrow } = useNarrowScreen(992)
        return { isNarrow }
    },
    watch: {
        isNarrow() {
            this.$nextTick(() => {
                this.$refs.aiLogTableRef?.doLayout?.()
            })
        }
    },
    data() {
        return {
            loading: false,
            statisticsLoading: false,
            chartsOpen: false,
            listError: '',
            logList: [],
            total: 0,
            statistics: {},
            dateRange: [],
            queryParams: {
                pageNum: 1,
                pageSize: 20,
                intent: undefined,
                writeStatus: undefined
            },
            intentOptions: [
                {value: 'bookkeeping', label: '记账'},
                {value: 'todo', label: '待办'},
                {value: 'diary_write', label: '写日记'},
                {value: 'diary_analysis', label: '日记分析'},
                {value: 'analysis', label: '消费分析'},
                {value: 'note', label: '笔记'},
                {value: 'life_report', label: '生活报告'},
                {value: 'life_reminder', label: '生活提醒'},
                {value: 'chat', label: '聊天'}
            ]
        }
    },
    computed: {
        intentDistributionData() {
            return (this.statistics.intentDistribution || []).map(item => ({
                name: this.getIntentLabel(item.name),
                value: Number(item.value)
            }))
        },
        dailyTrendData() {
            const daily = this.statistics.dailyCounts || []
            return {
                dateData: daily.map(item => item.date),
                oneData: daily.map(item => Number(item.count))
            }
        }
    },
    created() {
        this.getList()
        this.getStatistics()
    },
    methods: {
        refreshAll() {
            this.listError = ''
            this.getList()
            this.getStatistics()
        },
        getList() {
            this.loading = true
            listAiLog(this.queryParams).then(res => {
                this.logList = res.rows || []
                this.total = res.total || 0
            }).catch(() => {
                this.listError = 'AI 操作日志加载失败，请稍后重试'
            }).finally(() => {
                this.loading = false
            })
        },
        getStatistics() {
            this.statisticsLoading = true
            const params = {}
            if (this.dateRange && this.dateRange.length === 2) {
                params.beginTime = this.dateRange[0]
                params.endTime = this.dateRange[1]
            }
            getAiLogStatistics(params).then(res => {
                this.statistics = res.data || {}
            }).catch(() => {
                this.listError = 'AI 统计数据加载失败，请稍后重试'
            }).finally(() => {
                this.statisticsLoading = false
            })
        },
        handleQuery() {
            this.queryParams.pageNum = 1
            this.getList()
            this.getStatistics()
        },
        resetQuery() {
            this.dateRange = []
            this.queryParams = {pageNum: 1, pageSize: 20, intent: undefined, writeStatus: undefined}
            this.handleQuery()
        },
        formatConfidence(val) {
            if (!val) return '0%'
            return (Number(val) * 100).toFixed(1) + '%'
        },
        formatDuration(val) {
            if (!val) return '0ms'
            return Math.round(Number(val)) + 'ms'
        },
        getIntentLabel(intent) {
            const map = {bookkeeping: '记账', todo: '待办', diary_write: '写日记', diary_analysis: '日记分析',
                analysis: '消费分析', note: '笔记', life_report: '生活报告', life_reminder: '生活提醒', chat: '聊天'}
            return map[intent] || intent
        },
        getIntentTagType(intent) {
            const map = {bookkeeping: '', todo: 'success', diary_write: 'warning', diary_analysis: 'info',
                analysis: 'danger', chat: 'info'}
            return map[intent] || ''
        },
        getConfidenceClass(confidence) {
            if (!confidence) return ''
            const val = Number(confidence)
            if (val >= 0.7) return 'conf-high'
            if (val >= 0.5) return 'conf-medium'
            return 'conf-low'
        },
        getWriteStatusType(status) {
            const map = {draft: 'warning', confirmed: 'success', cancelled: 'info', failed: 'danger'}
            return map[status] || ''
        }
    }
}
</script>

<style scoped>
.ai-log-page {
    padding: 20px;
    background: var(--pnkx-bg);
}

.metric-row {
    margin-bottom: 18px;
}

.chart-row {
    row-gap: 18px;
}

.panel-card,
.metric-card {
    background: var(--pnkx-surface);
    border: 1px solid var(--pnkx-border);
    border-radius: var(--pnkx-radius-lg);
    box-shadow: var(--pnkx-shadow-sm);
}

.panel-card :deep(.el-card__header) {
    padding: 14px 18px;
    font-weight: 600;
    color: var(--pnkx-text);
    background: var(--pnkx-surface-muted);
    border-bottom-color: var(--pnkx-border);
}

.panel-card :deep(.el-card__body) {
    padding: 18px;
}

.chart-panel {
    height: 100%;
}

.stat-card {
    display: flex;
    align-items: center;
    justify-content: space-between;
    position: relative;
    height: 100%;
    overflow: hidden;
}

.metric-card::before {
    position: absolute;
    top: 0;
    left: 0;
    width: 4px;
    height: 100%;
    content: "";
    background: var(--el-color-primary);
}

.metric-card--confidence::before {
    background: var(--el-color-success);
}

.metric-card--duration::before {
    background: var(--el-color-warning);
}

.stat-card :deep(.el-card__body) {
    display: flex;
    align-items: center;
    justify-content: space-between;
    width: 100%;
    padding: 20px 22px;
}

.stat-card__label {
    font-size: 14px;
    color: var(--el-text-color-secondary);
    margin-bottom: 8px;
}

.stat-card__value {
    font-size: 28px;
    font-weight: 600;
    line-height: 1.2;
    color: var(--el-text-color-primary);
}

.stat-card__icon {
    color: var(--el-color-primary);
    opacity: 0.18;
}

.filter-form {
    display: flex;
    flex-wrap: wrap;
    gap: 0 12px;
    padding: 14px;
    margin-bottom: 16px;
    background: var(--pnkx-surface-muted);
    border: 1px solid var(--pnkx-border);
    border-radius: 8px;
}

.filter-form :deep(.el-form-item) {
    margin-right: 0;
    margin-bottom: 12px;
}

.filter-form :deep(.el-date-editor) {
    width: 260px;
}

.filter-form :deep(.el-select) {
    width: 160px;
}

.filter-actions {
    margin-left: auto;
}

.log-table {
    border: 1px solid var(--pnkx-border);
    border-radius: 8px;
    overflow: hidden;
}

.log-table :deep(th.el-table__cell) {
    background: var(--pnkx-surface-muted);
    color: var(--pnkx-text-secondary);
    font-weight: 600;
}

.conf-high { color: var(--el-color-success); font-weight: 600; }
.conf-medium { color: var(--el-color-warning); font-weight: 600; }
.conf-low { color: var(--el-color-danger); font-weight: 600; }

@media (max-width: 991.98px) {
    .stat-card :deep(.el-card__body) {
        padding: 12px;
    }

    .stat-card__icon {
        display: none;
    }

    .stat-card__value {
        font-size: 20px;
    }
}

@media (max-width: 768px) {
    .ai-log-page {
        padding: 14px;
    }

    .filter-form {
        display: block;
    }

    .filter-form :deep(.el-date-editor),
    .filter-form :deep(.el-select) {
        width: 100%;
    }

    .filter-actions {
        margin-left: 0;
    }
}
</style>
