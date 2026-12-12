<!--
 * @File: AI 运行观测（TD-02）
 * @Description: 基于 px_ai_run / px_ai_run_span 的只读看板：
 *   天数筛选（7/30）→ 汇总卡片 + Token 趋势/调用量折线 + Profile 调用饼图 + 近期失败明细
-->
<template>
    <div class="pnkx-p1-page pnkx-table-layout">
        <div class="pnkx-page-toolbar">
            <el-radio-group v-model="days" size="small" @change="refreshAll">
                <el-radio-button :value="7">近 7 天</el-radio-button>
                <el-radio-button :value="30">近 30 天</el-radio-button>
            </el-radio-group>
            <el-button type="primary" icon="Refresh" size="small" :loading="loading" @click="refreshAll">
                刷新
            </el-button>
            <el-button icon="Connection" size="small" :loading="probing" @click="runProbe">
                Embedding 探针
            </el-button>
        </div>

        <el-alert v-if="loadError" :title="loadError" type="error" show-icon :closable="false"
                  class="pnkx-state-banner">
            <template #default>
                <el-button size="small" type="primary" plain @click="refreshAll">重试加载</el-button>
            </template>
        </el-alert>

        <!-- 汇总卡片 -->
        <el-row :gutter="12" class="stat-cards">
            <el-col v-for="card in statCards" :key="card.label" :xs="12" :sm="6">
                <el-card shadow="never" class="stat-card">
                    <div class="stat-card__label">{{ card.label }}</div>
                    <div class="stat-card__value">{{ card.value }}</div>
                    <div v-if="card.sub" class="stat-card__sub">{{ card.sub }}</div>
                </el-card>
            </el-col>
        </el-row>

        <!-- 图表 -->
        <el-row :gutter="12">
            <el-col :xs="24" :lg="14">
                <el-card shadow="never" header="Token 与调用量趋势" class="chart-card">
                    <div v-loading="loading" class="chart chart--line" ref="lineRef"></div>
                </el-card>
            </el-col>
            <el-col :xs="24" :lg="10">
                <el-card shadow="never" header="Profile 调用分布" class="chart-card">
                    <div v-loading="loading" class="chart chart--pie" ref="pieRef"></div>
                </el-card>
            </el-col>
        </el-row>

        <!-- Embedding 探针结果 -->
        <el-card v-if="probe" shadow="never" class="probe-card"
                 :header="`Embedding 探针（模型 ${probe.model || '-'}）`">
            <el-descriptions :column="3" size="small" border>
                <el-descriptions-item label="端点连通">
                    <el-tag :type="probe.probeOk ? 'success' : 'danger'" size="small">
                        {{ probe.probeOk ? '正常' : '异常' }}
                    </el-tag>
                </el-descriptions-item>
                <el-descriptions-item label="延迟">{{ probe.probeLatencyMs }} ms</el-descriptions-item>
                <el-descriptions-item label="返回维度">
                    {{ probe.returnedDims }}（配置 {{ probe.configuredDims }}）
                </el-descriptions-item>
                <el-descriptions-item label="向量覆盖">
                    {{ probe.available ? (probe.coverageRatio * 100).toFixed(1) + '%' : '不可用' }}
                </el-descriptions-item>
                <el-descriptions-item label="未向量化分块">
                    {{ probe.unvectorizedChunks ?? '—' }}
                </el-descriptions-item>
                <el-descriptions-item label="说明">{{ probe.error || '—' }}</el-descriptions-item>
            </el-descriptions>
        </el-card>

        <!-- 近期失败明细 -->
        <el-card shadow="never" header="近期失败 / 取消" class="error-card">
            <el-table :data="errors.rows" v-loading="errorsLoading" size="small">
                <el-table-column label="Run" prop="runId" width="90" />
                <el-table-column label="Profile" prop="profile" width="140" />
                <el-table-column label="通道" prop="channel" width="110" />
                <el-table-column label="执行主体" prop="actorKey" min-width="160" show-overflow-tooltip />
                <el-table-column label="状态" width="100">
                    <template #default="{ row }">
                        <el-tag :type="row.status === 'cancelled' ? 'info' : 'danger'" size="small">
                            {{ row.status === 'cancelled' ? '已取消' : '失败' }}
                        </el-tag>
                    </template>
                </el-table-column>
                <el-table-column label="错误码" prop="errorCode" width="140" />
                <el-table-column label="失败环节" prop="failedSpan" min-width="140" show-overflow-tooltip />
                <el-table-column label="开始时间" prop="createTime" width="170" />
            </el-table>
            <el-pagination
                v-model:current-page="errorsQuery.pageNum"
                :page-size="errorsQuery.pageSize"
                :total="errors.total"
                layout="total, prev, pager, next"
                class="error-pagination"
                @current-change="loadErrors"
            />
        </el-card>
    </div>
</template>

<script setup>
import { computed, getCurrentInstance, nextTick, onMounted, onUnmounted, reactive, ref } from 'vue'
import echarts from '@/utils/echarts'
import request from '@/utils/request'
import { getByProfile, getDailySummary, listRecentErrors } from '@/api/px/ai/observability'

const { proxy } = getCurrentInstance()
const days = ref(7)
const loading = ref(false)
const loadError = ref('')
const daily = ref([])
const profiles = ref([])

const errors = reactive({ rows: [], total: 0 })
const errorsLoading = ref(false)
const errorsQuery = reactive({ pageNum: 1, pageSize: 20 })

const probing = ref(false)
const probe = ref(null)

const lineRef = ref(null)
const pieRef = ref(null)
let lineChart = null
let pieChart = null

const totals = computed(() => {
    const sum = (key) => daily.value.reduce((acc, row) => acc + (row[key] || 0), 0)
    const calls = sum('calls')
    const ok = sum('succeeded')
    return {
        calls,
        okRate: calls ? ((ok / calls) * 100).toFixed(1) + '%' : '—',
        inputTokens: sum('inputTokens'),
        outputTokens: sum('outputTokens')
    }
})

const statCards = computed(() => [
    { label: '总调用量', value: totals.value.calls },
    { label: '成功率', value: totals.value.okRate },
    { label: '输入 Token', value: totals.value.inputTokens.toLocaleString() },
    { label: '输出 Token', value: totals.value.outputTokens.toLocaleString() }
])

function renderLine() {
    if (!lineRef.value) return
    const rows = daily.value
    const option = {
        tooltip: { trigger: 'axis' },
        legend: { bottom: 0 },
        grid: { left: 48, right: 48, top: 24, bottom: 48 },
        xAxis: { type: 'category', data: rows.map((row) => row.day) },
        yAxis: [
            { type: 'value', name: 'Token' },
            { type: 'value', name: '调用', splitLine: { show: false } }
        ],
        series: [
            { name: '输入 Token', type: 'line', smooth: true, data: rows.map((row) => row.inputTokens) },
            { name: '输出 Token', type: 'line', smooth: true, data: rows.map((row) => row.outputTokens) },
            {
                name: '调用量', type: 'bar', yAxisIndex: 1, barMaxWidth: 18,
                itemStyle: { opacity: 0.4 }, data: rows.map((row) => row.calls)
            }
        ]
    }
    if (!lineChart) lineChart = echarts.init(lineRef.value)
    lineChart.setOption(option, true)
}

function renderPie() {
    if (!pieRef.value) return
    const option = {
        tooltip: { trigger: 'item', formatter: '{b}: {c} 次（{d}%)' },
        legend: { bottom: 0 },
        series: [
            {
                type: 'pie', radius: ['38%', '62%'],
                label: { formatter: '{b}\n{d}%' },
                data: profiles.value.map((row) => ({ name: row.profile, value: row.calls }))
            }
        ]
    }
    if (!pieChart) pieChart = echarts.init(pieRef.value)
    pieChart.setOption(option, true)
}

function handleResize() {
    lineChart?.resize()
    pieChart?.resize()
}

async function loadSummary() {
    loading.value = true
    loadError.value = ''
    try {
        const [summaryRes, profileRes] = await Promise.all([
            getDailySummary(days.value), getByProfile(days.value)
        ])
        daily.value = summaryRes.data || []
        profiles.value = profileRes.data || []
        await nextTick()
        renderLine()
        renderPie()
    } catch (e) {
        loadError.value = e.message || '观测数据加载失败'
    } finally {
        loading.value = false
    }
}

async function loadErrors() {
    errorsLoading.value = true
    try {
        const res = await listRecentErrors(errorsQuery)
        errors.rows = res.rows || []
        errors.total = res.total || 0
    } catch (e) {
        proxy.$modal?.msgError?.(e.message || '失败明细加载失败')
    } finally {
        errorsLoading.value = false
    }
}

async function runProbe() {
    probing.value = true
    try {
        const res = await request({ url: '/ai/knowledge/embedding-probe', method: 'get' })
        probe.value = res.data
    } catch (e) {
        proxy.$modal?.msgError?.(e.message || '探针执行失败')
    } finally {
        probing.value = false
    }
}

function refreshAll() {
    loadSummary()
    loadErrors()
}

onMounted(() => {
    refreshAll()
    window.addEventListener('resize', handleResize)
})
onUnmounted(() => {
    window.removeEventListener('resize', handleResize)
    lineChart?.dispose()
    pieChart?.dispose()
    lineChart = pieChart = null
})
</script>

<style scoped lang="scss">
.stat-cards {
    margin: 12px 0;
}
.stat-card__label {
    font-size: 13px;
    color: var(--el-text-color-secondary);
}
.stat-card__value {
    margin-top: 4px;
    font-size: 24px;
    font-weight: 600;
}
.stat-card__sub {
    margin-top: 2px;
    font-size: 12px;
    color: var(--el-text-color-secondary);
}
.chart-card {
    margin-bottom: 12px;
}
.chart {
    width: 100%;
}
.chart--line {
    height: 320px;
}
.chart--pie {
    height: 320px;
}
.probe-card,
.error-card {
    margin-bottom: 12px;
}
.error-pagination {
    margin-top: 10px;
    justify-content: flex-end;
}
</style>
