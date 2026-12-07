<template>
    <div class="app-container cache-monitor-page" v-loading="loading">
        <header class="pnkx-page-head">
            <div class="pnkx-page-head__copy">
                <h1 class="pnkx-page-head__title">缓存监控</h1>
                <p class="pnkx-page-head__desc">查看 Redis 实例状态、命令分布与内存占用；清理缓存前须经二次确认</p>
            </div>
            <div class="pnkx-page-head__actions">
                <el-button icon="Refresh" size="small" :loading="loading" @click="getList">刷新指标</el-button>
                <el-button
                    type="danger"
                    plain
                    icon="Delete"
                    size="small"
                    v-hasPermi="['system:config:remove']"
                    @click="handleClearConfigCache"
                >清空参数缓存</el-button>
                <el-button
                    type="danger"
                    plain
                    icon="Delete"
                    size="small"
                    v-hasPermi="['system:dict:remove']"
                    @click="handleClearDictCache"
                >清空字典缓存</el-button>
            </div>
        </header>

        <el-alert
            v-if="loadError"
            :title="loadError"
            type="error"
            show-icon
            :closable="false"
            class="pnkx-state-banner"
        >
            <template #default>
                <el-button size="small" type="primary" plain @click="getList">重新采集</el-button>
            </template>
        </el-alert>

        <el-row :gutter="16">
            <el-col :span="24" class="card-box">
                <el-card shadow="never">
                    <template #header><span>基本信息</span></template>
                    <div class="info-table-wrap">
                        <table cellspacing="0" class="info-table">
                            <tbody>
                            <tr>
                                <td class="is-key">Redis 版本</td>
                                <td class="is-mono">{{ cache.info ? cache.info.redis_version : '-' }}</td>
                                <td class="is-key">运行模式</td>
                                <td>{{ cache.info ? (cache.info.redis_mode === 'standalone' ? '单机' : '集群') : '-' }}</td>
                                <td class="is-key">端口</td>
                                <td class="is-num">{{ cache.info ? cache.info.tcp_port : '-' }}</td>
                                <td class="is-key">客户端数</td>
                                <td class="is-num">{{ cache.info ? cache.info.connected_clients : '-' }}</td>
                            </tr>
                            <tr>
                                <td class="is-key">运行时间(天)</td>
                                <td class="is-num">{{ cache.info ? cache.info.uptime_in_days : '-' }}</td>
                                <td class="is-key">使用内存</td>
                                <td class="is-num">{{ cache.info ? cache.info.used_memory_human : '-' }}</td>
                                <td class="is-key">使用 CPU</td>
                                <td class="is-num">
                                    {{ cache.info && cache.info.used_cpu_user_children != null ? parseFloat(cache.info.used_cpu_user_children).toFixed(2) : '-' }}
                                </td>
                                <td class="is-key">内存配置</td>
                                <td class="is-num">{{ cache.info ? cache.info.maxmemory_human : '-' }}</td>
                            </tr>
                            <tr>
                                <td class="is-key">AOF 是否开启</td>
                                <td>{{ cache.info ? (cache.info.aof_enabled === '0' ? '否' : '是') : '-' }}</td>
                                <td class="is-key">RDB 是否成功</td>
                                <td>{{ cache.info ? cache.info.rdb_last_bgsave_status : '-' }}</td>
                                <td class="is-key">Key 数量</td>
                                <td class="is-num">{{ cache.dbSize != null ? cache.dbSize : '-' }}</td>
                                <td class="is-key">网络入口/出口</td>
                                <td class="is-num">
                                    {{ cache.info ? `${cache.info.instantaneous_input_kbps}kps / ${cache.info.instantaneous_output_kbps}kps` : '-' }}
                                </td>
                            </tr>
                            </tbody>
                        </table>
                    </div>
                </el-card>
            </el-col>

            <el-col :xs="24" :sm="24" :md="12" class="card-box">
                <el-card shadow="never">
                    <template #header><span>命令统计</span></template>
                    <div ref="commandstats" class="chart-box" />
                </el-card>
            </el-col>

            <el-col :xs="24" :sm="24" :md="12" class="card-box">
                <el-card shadow="never">
                    <template #header><span>内存消耗</span></template>
                    <div ref="usedmemory" class="chart-box" />
                </el-card>
            </el-col>
        </el-row>
    </div>
</template>

<script>
import { getCache } from '@/api/monitor/cache'
import { clearCache as clearConfigCache } from '@/api/system/config'
import { clearCache as clearDictCache } from '@/api/system/dict/type'
import echarts from '@/utils/echarts'

export default {
    name: 'Cache',
    data() {
        return {
            loading: false,
            loadError: '',
            commandstats: null,
            usedmemory: null,
            cache: {}
        }
    },
    computed: {
        currentTheme() {
            return this.$store?.state?.app?.theme || 'light'
        }
    },
    watch: {
        currentTheme() {
            this.$nextTick(() => {
                this.renderCharts()
            })
        }
    },
    created() {
        this.getList()
    },
    mounted() {
        window.addEventListener('resize', this.handleResize)
    },
    beforeUnmount() {
        window.removeEventListener('resize', this.handleResize)
        this.disposeCharts()
    },
    methods: {
        readToken(name, fallback) {
            if (typeof window === 'undefined') return fallback
            const val = getComputedStyle(document.documentElement).getPropertyValue(name).trim()
            return val || fallback
        },
        disposeCharts() {
            if (this.commandstats) {
                this.commandstats.dispose()
                this.commandstats = null
            }
            if (this.usedmemory) {
                this.usedmemory.dispose()
                this.usedmemory = null
            }
        },
        handleResize() {
            this.commandstats?.resize?.()
            this.usedmemory?.resize?.()
        },
        getList() {
            this.loading = true
            this.loadError = ''
            getCache().then(response => {
                this.cache = response.data || {}
                this.loading = false
                this.$nextTick(() => {
                    this.renderCharts()
                })
            }).catch(() => {
                this.loading = false
                this.loadError = '缓存监控数据加载失败，请检查 Redis 连接后重试'
            })
        },
        renderCharts() {
            if (!this.$refs.commandstats || !this.$refs.usedmemory || !this.cache.info) return
            this.disposeCharts()

            const textColor = this.readToken('--pnkx-text', '#1c2430')
            const textSecondary = this.readToken('--pnkx-text-secondary', '#5b6675')
            const surfaceColor = this.readToken('--pnkx-surface', '#ffffff')
            const borderColor = this.readToken('--pnkx-border', '#d8dee7')
            const primary = this.readToken('--pnkx-primary', '#2563eb')
            const success = this.readToken('--pnkx-success', '#166534')
            const warning = this.readToken('--pnkx-warning', '#92400e')
            const danger = this.readToken('--pnkx-danger', '#dc2626')
            const info = this.readToken('--pnkx-info', '#0284c7')
            const trackBg = this.readToken('--pnkx-surface-muted', '#eef2f7')

            this.commandstats = echarts.init(this.$refs.commandstats)
            this.commandstats.setOption({
                backgroundColor: 'transparent',
                color: [primary, info, success, warning, danger],
                tooltip: {
                    trigger: 'item',
                    backgroundColor: surfaceColor,
                    borderColor: borderColor,
                    textStyle: { color: textColor },
                    formatter: '{a} <br/>{b} : {c} ({d}%)'
                },
                legend: {
                    bottom: 8,
                    textStyle: { color: textSecondary }
                },
                series: [
                    {
                        name: '命令',
                        type: 'pie',
                        roseType: 'radius',
                        radius: [20, 108],
                        center: ['50%', '44%'],
                        label: { color: textColor },
                        labelLine: { lineStyle: { color: borderColor } },
                        data: this.cache.commandStats || [],
                        animationEasing: 'cubicInOut',
                        animationDuration: 600
                    }
                ]
            })

            const memHuman = this.cache.info.used_memory_human || '0M'
            const memNumeric = Number.isFinite(parseFloat(memHuman)) ? parseFloat(memHuman) : 0
            this.usedmemory = echarts.init(this.$refs.usedmemory)
            this.usedmemory.setOption({
                backgroundColor: 'transparent',
                tooltip: {
                    backgroundColor: surfaceColor,
                    borderColor: borderColor,
                    textStyle: { color: textColor },
                    formatter: `{b} <br/>{a} : ${memHuman}`
                },
                series: [
                    {
                        name: '峰值',
                        type: 'gauge',
                        min: 0,
                        max: 1000,
                        progress: { show: true, width: 12, itemStyle: { color: primary } },
                        axisLine: { lineStyle: { width: 12, color: [[1, trackBg]] } },
                        axisTick: { lineStyle: { color: borderColor } },
                        splitLine: { lineStyle: { color: borderColor } },
                        axisLabel: { color: textSecondary, distance: 16 },
                        pointer: { itemStyle: { color: primary } },
                        title: { color: textSecondary, fontSize: 13, offsetCenter: [0, '68%'] },
                        detail: {
                            valueAnimation: true,
                            color: textColor,
                            fontSize: 22,
                            fontWeight: 700,
                            offsetCenter: [0, '42%'],
                            formatter: () => memHuman
                        },
                        data: [{ value: memNumeric, name: '内存消耗' }]
                    }
                ]
            })
        },
        handleClearConfigCache() {
            this.$confirm('高危操作：确认清空系统参数缓存吗？清理后系统将重新从数据库加载全部参数配置。', '清空缓存确认', {
                confirmButtonText: '确认清空',
                cancelButtonText: '取消',
                type: 'warning',
                confirmButtonClass: 'el-button--danger'
            }).then(() => clearConfigCache()).then(() => {
                this.msgSuccess('系统参数缓存已清空')
                this.getList()
            }).catch(() => {})
        },
        handleClearDictCache() {
            this.$confirm('高危操作：确认清空系统字典缓存吗？清理后字典项将在下次访问时重新加载。', '清空缓存确认', {
                confirmButtonText: '确认清空',
                cancelButtonText: '取消',
                type: 'warning',
                confirmButtonClass: 'el-button--danger'
            }).then(() => clearDictCache()).then(() => {
                this.msgSuccess('系统字典缓存已清空')
                this.getList()
            }).catch(() => {})
        }
    }
}
</script>

<style lang="scss" scoped>
.cache-monitor-page {
    padding: 20px;
    background: var(--pnkx-bg);
    min-height: calc(100vh - 84px);
}

.card-box {
    margin-bottom: 16px;

    :deep(.el-card) {
        border-radius: var(--pnkx-radius-lg);
        border: 1px solid var(--pnkx-border);
        background: var(--pnkx-surface);
    }

    :deep(.el-card__header) {
        padding: 14px 18px;
        border-bottom: 1px solid var(--pnkx-border);
        font-size: 15px;
        font-weight: 600;
        color: var(--pnkx-text);
    }

    :deep(.el-card__body) {
        padding: 14px 18px;
    }
}

.info-table-wrap {
    width: 100%;
    overflow-x: auto;
}

.info-table {
    border-collapse: separate;
    border-spacing: 0;
    width: 100%;
    border: 1px solid var(--pnkx-border);
    border-radius: 8px;
    overflow: hidden;

    td {
        padding: 10px 14px;
        border-bottom: 1px solid var(--pnkx-border-soft);
        font-size: 13px;
        color: var(--pnkx-text);
    }

    tbody tr:last-child td {
        border-bottom: none;
    }

    tbody tr:hover td {
        background: var(--pnkx-surface-muted);
    }

    .is-key {
        color: var(--pnkx-text-secondary);
        background: var(--pnkx-surface-muted);
        white-space: nowrap;
    }

    .is-num {
        font-variant-numeric: tabular-nums;
        white-space: nowrap;
    }

    .is-mono {
        font-family: var(--font-mono, monospace);
    }
}

.chart-box {
    width: 100%;
    height: 360px;
}

@media (max-width: 991px) {
    .cache-monitor-page {
        padding: 14px;
    }

    .chart-box {
        height: 300px;
    }
}
</style>
