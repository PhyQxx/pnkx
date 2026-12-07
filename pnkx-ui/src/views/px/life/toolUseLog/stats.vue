<!--
 * @File: stats
 * @Author: PHY
 * @Description: 工具使用统计组件（供 system/toolsConfig 第二个 Tab 嵌入，亦支持独立路由访问）
 * 上：各工具使用次数条形统计（时间范围筛选）
 * 下：使用明细分页表
-->
<template>
    <div class="tool-use-stats pnkx-p1-page">
        <header class="pnkx-page-head">
            <div class="pnkx-page-head__copy">
                <h1 class="pnkx-page-head__title">工具使用统计</h1>
                <p class="pnkx-page-head__desc">按工具与时间区间统计使用频次，并支持查看小程序、H5 与 App 来源明细</p>
            </div>
            <div class="pnkx-page-head__actions">
                <el-button icon="Refresh" size="small" :loading="loading || statsLoading" @click="refreshAll">刷新数据</el-button>
            </div>
        </header>

        <!-- 筛选 -->
        <el-form :inline="true" class="stats-filter-form">
            <el-form-item label="工具">
                <el-select
                    v-model="queryParams.toolId"
                    placeholder="全部工具"
                    clearable
                    filterable
                    size="small"
                    style="width: 220px"
                    @change="handleQuery"
                >
                    <el-option
                        v-for="t in statList"
                        :key="t.toolId"
                        :label="t.toolName || t.toolId"
                        :value="t.toolId"
                    />
                </el-select>
            </el-form-item>
            <el-form-item label="时间范围">
                <el-date-picker
                    v-model="dateRange"
                    type="daterange"
                    range-separator="至"
                    start-placeholder="开始日期"
                    end-placeholder="结束日期"
                    value-format="YYYY-MM-DD"
                    size="small"
                    style="width: 260px"
                    @change="handleQuery"
                />
            </el-form-item>
            <el-form-item>
                <el-button type="primary" icon="Search" size="small" @click="handleQuery">查询</el-button>
                <el-button icon="Refresh" size="small" @click="resetQuery">重置</el-button>
            </el-form-item>
        </el-form>

        <el-alert
            v-if="loadError"
            :title="loadError"
            type="error"
            show-icon
            :closable="false"
            class="pnkx-state-banner"
        >
            <template #default>
                <el-button size="small" type="primary" plain @click="refreshAll">重试加载</el-button>
            </template>
        </el-alert>

        <!-- 统计视图 -->
        <el-card shadow="never" class="stats-card" v-loading="statsLoading">
            <template #header>
                <div class="stats-card__header">
                    <span>各工具使用次数（{{ dateRange && dateRange.length ? dateRange[0] + ' ~ ' + dateRange[1] : '全部时间' }}）</span>
                    <span class="stats-card__summary">合计 {{ totalUsageCount }} 次</span>
                </div>
            </template>
            <div v-if="!statsLoading && statList.length === 0" class="stats-empty">暂无工具使用统计数据</div>
            <div v-else class="stats-bars">
                <div v-for="row in statList" :key="row.toolId" class="stats-bar-row">
                    <span class="stats-bar-name" :title="row.toolName || row.toolId">{{ row.toolName || row.toolId }}</span>
                    <div class="stats-bar-track" role="progressbar" :aria-valuenow="row.useCount" :aria-valuemax="maxUseCount">
                        <div class="stats-bar-fill" :style="{ width: barWidth(row.useCount) }"></div>
                    </div>
                    <span class="stats-bar-count">{{ row.useCount }}</span>
                    <span v-if="!isNarrow" class="stats-bar-time">{{ row.lastUsedTime || '-' }}</span>
                </div>
            </div>
        </el-card>

        <!-- 明细表 -->
        <div class="detail-header">
            <span class="detail-title">使用明细</span>
            <span class="detail-total">共 {{ total }} 条</span>
        </div>
        <div class="table-main-area">
            <el-table ref="logTableRef" :data="logList" v-loading="loading" border stripe size="small">
                <el-table-column label="时间" prop="createTime" width="168" align="center"/>
                <el-table-column label="工具" prop="toolName" min-width="140" show-overflow-tooltip>
                    <template #default="{ row }">
                        {{ row.toolName || row.toolId }}
                    </template>
                </el-table-column>
                <el-table-column label="来源" prop="source" width="96" align="center">
                    <template #default="{ row }">
                        <el-tag size="small" :type="sourceTagType(row.source)">{{ sourceText(row.source) }}</el-tag>
                    </template>
                </el-table-column>
                <el-table-column v-if="!isNarrow" label="IP" prop="ip" width="150" align="center" show-overflow-tooltip/>
            </el-table>
        </div>

        <pagination
            v-show="total > queryParams.pageSize"
            :total="total"
            v-model:page="queryParams.pageNum"
            v-model:limit="queryParams.pageSize"
            @pagination="getList"
        />
    </div>
</template>

<script>
import { listToolUseLog, statsToolUseLog } from '@/api/px/life/toolUseLog'
import { useNarrowScreen } from '@/composables/useNarrowScreen'

const SOURCE_MAP = {
    mp: { text: '小程序', type: 'success' },
    h5: { text: 'H5', type: 'warning' },
    app: { text: 'App', type: 'primary' }
}

export default {
    name: 'ToolUseStats',
    setup() {
        const { isNarrow } = useNarrowScreen(992)
        return { isNarrow }
    },
    watch: {
        isNarrow() {
            this.$nextTick(() => {
                this.$refs.logTableRef?.doLayout?.()
            })
        }
    },
    data() {
        return {
            loading: false,
            statsLoading: false,
            loadError: '',
            logList: [],
            total: 0,
            statList: [],
            queryParams: {
                pageNum: 1,
                pageSize: 20,
                toolId: undefined
            },
            dateRange: []
        }
    },
    computed: {
        maxUseCount() {
            return Math.max(...this.statList.map(r => Number(r.useCount) || 0), 1)
        },
        totalUsageCount() {
            return this.statList.reduce((sum, r) => sum + (Number(r.useCount) || 0), 0)
        }
    },
    created() {
        this.refreshAll()
    },
    methods: {
        refreshAll() {
            this.loadError = ''
            this.getList()
            this.getStats()
        },
        /** 明细列表 */
        getList() {
            this.loading = true
            const params = {
                ...this.queryParams,
                beginTime: this.dateRange && this.dateRange.length ? this.dateRange[0] : undefined,
                endTime: this.dateRange && this.dateRange.length ? this.dateRange[1] : undefined
            }
            listToolUseLog(params).then(res => {
                this.logList = res.rows || []
                this.total = res.total || 0
                this.loading = false
            }).catch(() => {
                this.loading = false
                this.loadError = '工具使用明细加载失败，请稍后重试'
            })
        },
        /** 统计（跟随时间范围筛选） */
        getStats() {
            this.statsLoading = true
            const params = {
                beginTime: this.dateRange && this.dateRange.length ? this.dateRange[0] : undefined,
                endTime: this.dateRange && this.dateRange.length ? this.dateRange[1] : undefined
            }
            statsToolUseLog(params).then(res => {
                this.statList = res.data || []
                this.statsLoading = false
            }).catch(() => {
                this.statsLoading = false
                this.loadError = '工具使用统计加载失败，请稍后重试'
            })
        },
        /** 查询（分页归 1） */
        handleQuery() {
            this.queryParams.pageNum = 1
            this.refreshAll()
        },
        /** 重置 */
        resetQuery() {
            this.dateRange = []
            this.queryParams.toolId = undefined
            this.handleQuery()
        },
        /** 统计条形宽度（按最大次数归一） */
        barWidth(useCount) {
            return Math.max(4, Math.round((Number(useCount) || 0) / this.maxUseCount * 100)) + '%'
        },
        sourceText(source) {
            return (SOURCE_MAP[source] || {}).text || (source || '-')
        },
        sourceTagType(source) {
            return (SOURCE_MAP[source] || {}).type || 'info'
        }
    }
}
</script>

<style lang="scss" scoped>
.tool-use-stats {
    padding: 20px;
    min-height: calc(100vh - 84px);
    background: var(--pnkx-bg);
    color: var(--pnkx-text);
}

.stats-filter-form {
    padding: 14px 16px 2px;
    margin-bottom: 16px;
    background: var(--pnkx-surface);
    border: 1px solid var(--pnkx-border);
    border-radius: var(--pnkx-radius-lg);
}

.stats-card {
    margin-bottom: 16px;
    background: var(--pnkx-surface);
    border: 1px solid var(--pnkx-border);
    border-radius: var(--pnkx-radius-lg);
}

.stats-card__header {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 12px;
    font-size: 14px;
    font-weight: 600;
    color: var(--pnkx-text);
}

.stats-card__summary {
    font-size: 12px;
    font-weight: 600;
    color: var(--pnkx-primary);
    background: var(--pnkx-primary-soft);
    padding: 2px 10px;
    border-radius: 999px;
    font-variant-numeric: tabular-nums;
}

.stats-empty {
    text-align: center;
    color: var(--pnkx-text-muted);
    font-size: 13px;
    padding: 24px 0;
}

.stats-bars {
    display: flex;
    flex-direction: column;
    gap: 12px;
}

.stats-bar-row {
    display: flex;
    align-items: center;
    gap: 12px;
}

.stats-bar-name {
    width: 120px;
    font-size: 13px;
    color: var(--pnkx-text);
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
    text-align: right;
    flex-shrink: 0;
}

.stats-bar-track {
    flex: 1;
    height: 14px;
    background: var(--pnkx-surface-muted);
    border: 1px solid var(--pnkx-border-soft);
    border-radius: 7px;
    overflow: hidden;
}

.stats-bar-fill {
    height: 100%;
    border-radius: 7px;
    background: var(--pnkx-primary);
    transition: width 0.3s ease;
}

.stats-bar-count {
    width: 52px;
    font-size: 13px;
    font-weight: 600;
    color: var(--pnkx-text);
    text-align: right;
    font-variant-numeric: tabular-nums;
    flex-shrink: 0;
}

.stats-bar-time {
    width: 156px;
    font-size: 12px;
    color: var(--pnkx-text-muted);
    font-variant-numeric: tabular-nums;
    flex-shrink: 0;
}

.detail-header {
    display: flex;
    align-items: center;
    justify-content: space-between;
    margin: 4px 0 10px;
}

.detail-title {
    font-size: 14px;
    font-weight: 600;
    color: var(--pnkx-text);
}

.detail-total {
    font-size: 12px;
    color: var(--pnkx-text-secondary);
    font-variant-numeric: tabular-nums;
}

@media (max-width: 991px) {
    .tool-use-stats {
        padding: 14px;
    }

    .stats-bar-name {
        width: 96px;
    }
}
</style>
