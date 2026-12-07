<template>
    <div class="app-container server-monitor-page" v-loading="loading">
        <header class="pnkx-page-head">
            <div class="pnkx-page-head__copy">
                <h1 class="pnkx-page-head__title">服务监控</h1>
                <p class="pnkx-page-head__desc">实时查看 CPU、内存、JVM 与磁盘健康状态，占用超过 80% 时自动警示标红</p>
            </div>
            <div class="pnkx-page-head__actions">
                <el-button icon="Refresh" size="small" :loading="loading" @click="getList">刷新指标</el-button>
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

        <!-- 4 指标概览卡 -->
        <el-row :gutter="16" class="kpi-row">
            <el-col :xs="24" :sm="12" :lg="6" v-for="kpi in kpiCards" :key="kpi.key" class="kpi-col">
                <div class="kpi-card" :class="{ 'is-danger': kpi.danger }">
                    <div class="kpi-card__head">
                        <span class="kpi-card__label">{{ kpi.label }}</span>
                        <span v-if="kpi.danger" class="kpi-card__alert">高占用</span>
                    </div>
                    <div class="kpi-card__value" :class="{ 'text-danger': kpi.danger }">{{ kpi.value }}</div>
                    <div class="kpi-card__sub">{{ kpi.sub }}</div>
                </div>
            </el-col>
        </el-row>

        <el-row :gutter="16">
            <el-col :xs="24" :sm="24" :md="12" class="card-box">
                <el-card shadow="never">
                    <template #header><span>CPU 负载</span></template>
                    <div class="info-table-wrap">
                        <table cellspacing="0" class="info-table">
                            <thead>
                            <tr>
                                <th>属性</th>
                                <th class="is-num">值</th>
                            </tr>
                            </thead>
                            <tbody>
                            <tr>
                                <td>核心数</td>
                                <td class="is-num">{{ server.cpu ? server.cpu.cpuNum : '-' }}</td>
                            </tr>
                            <tr>
                                <td>用户使用率</td>
                                <td class="is-num" :class="{ 'text-danger': server.cpu && Number(server.cpu.used) > 80 }">
                                    {{ server.cpu ? server.cpu.used + '%' : '-' }}
                                </td>
                            </tr>
                            <tr>
                                <td>系统使用率</td>
                                <td class="is-num">{{ server.cpu ? server.cpu.sys + '%' : '-' }}</td>
                            </tr>
                            <tr>
                                <td>当前空闲率</td>
                                <td class="is-num">{{ server.cpu ? server.cpu.free + '%' : '-' }}</td>
                            </tr>
                            </tbody>
                        </table>
                    </div>
                </el-card>
            </el-col>

            <el-col :xs="24" :sm="24" :md="12" class="card-box">
                <el-card shadow="never">
                    <template #header><span>内存与 JVM</span></template>
                    <div class="info-table-wrap">
                        <table cellspacing="0" class="info-table">
                            <thead>
                            <tr>
                                <th>属性</th>
                                <th class="is-num">系统内存</th>
                                <th class="is-num">JVM</th>
                            </tr>
                            </thead>
                            <tbody>
                            <tr>
                                <td>总内存</td>
                                <td class="is-num">{{ server.mem ? server.mem.total + 'G' : '-' }}</td>
                                <td class="is-num">{{ server.jvm ? server.jvm.total + 'M' : '-' }}</td>
                            </tr>
                            <tr>
                                <td>已用内存</td>
                                <td class="is-num">{{ server.mem ? server.mem.used + 'G' : '-' }}</td>
                                <td class="is-num">{{ server.jvm ? server.jvm.used + 'M' : '-' }}</td>
                            </tr>
                            <tr>
                                <td>剩余内存</td>
                                <td class="is-num">{{ server.mem ? server.mem.free + 'G' : '-' }}</td>
                                <td class="is-num">{{ server.jvm ? server.jvm.free + 'M' : '-' }}</td>
                            </tr>
                            <tr>
                                <td>使用率</td>
                                <td class="is-num" :class="{ 'text-danger': server.mem && Number(server.mem.usage) > 80 }">
                                    {{ server.mem ? server.mem.usage + '%' : '-' }}
                                </td>
                                <td class="is-num" :class="{ 'text-danger': server.jvm && Number(server.jvm.usage) > 80 }">
                                    {{ server.jvm ? server.jvm.usage + '%' : '-' }}
                                </td>
                            </tr>
                            </tbody>
                        </table>
                    </div>
                </el-card>
            </el-col>

            <el-col :span="24" class="card-box">
                <el-card shadow="never">
                    <template #header><span>服务器信息</span></template>
                    <div class="info-table-wrap">
                        <table cellspacing="0" class="info-table">
                            <tbody>
                            <tr>
                                <td class="is-key">服务器名称</td>
                                <td>{{ server.sys ? server.sys.computerName : '-' }}</td>
                                <td class="is-key">操作系统</td>
                                <td>{{ server.sys ? server.sys.osName : '-' }}</td>
                            </tr>
                            <tr>
                                <td class="is-key">服务器 IP</td>
                                <td class="is-mono">{{ server.sys ? server.sys.computerIp : '-' }}</td>
                                <td class="is-key">系统架构</td>
                                <td>{{ server.sys ? server.sys.osArch : '-' }}</td>
                            </tr>
                            </tbody>
                        </table>
                    </div>
                </el-card>
            </el-col>

            <el-col :span="24" class="card-box">
                <el-card shadow="never">
                    <template #header><span>Java 虚拟机信息</span></template>
                    <div class="info-table-wrap">
                        <table cellspacing="0" class="info-table">
                            <tbody>
                            <tr>
                                <td class="is-key">Java 名称</td>
                                <td>{{ server.jvm ? server.jvm.name : '-' }}</td>
                                <td class="is-key">Java 版本</td>
                                <td class="is-mono">{{ server.jvm ? server.jvm.version : '-' }}</td>
                            </tr>
                            <tr>
                                <td class="is-key">启动时间</td>
                                <td class="is-mono">{{ server.jvm ? server.jvm.startTime : '-' }}</td>
                                <td class="is-key">运行时长</td>
                                <td>{{ server.jvm ? server.jvm.runTime : '-' }}</td>
                            </tr>
                            <tr>
                                <td class="is-key">安装路径</td>
                                <td colspan="3" class="is-mono">{{ server.jvm ? server.jvm.home : '-' }}</td>
                            </tr>
                            <tr>
                                <td class="is-key">项目路径</td>
                                <td colspan="3" class="is-mono">{{ server.sys ? server.sys.userDir : '-' }}</td>
                            </tr>
                            </tbody>
                        </table>
                    </div>
                </el-card>
            </el-col>

            <el-col :span="24" class="card-box">
                <el-card shadow="never">
                    <template #header><span>磁盘状态</span></template>
                    <div class="info-table-wrap">
                        <table cellspacing="0" class="info-table">
                            <thead>
                            <tr>
                                <th>盘符路径</th>
                                <th>文件系统</th>
                                <th>盘符类型</th>
                                <th class="is-num">总大小</th>
                                <th class="is-num">可用大小</th>
                                <th class="is-num">已用大小</th>
                                <th class="is-num">已用百分比</th>
                            </tr>
                            </thead>
                            <tbody v-if="server.sysFiles && server.sysFiles.length">
                            <tr v-for="(drive, idx) in server.sysFiles" :key="drive.dirName || idx">
                                <td class="is-mono">{{ drive.dirName }}</td>
                                <td>{{ drive.sysTypeName }}</td>
                                <td>{{ drive.typeName }}</td>
                                <td class="is-num">{{ drive.total }}</td>
                                <td class="is-num">{{ drive.free }}</td>
                                <td class="is-num">{{ drive.used }}</td>
                                <td class="is-num" :class="{ 'text-danger': Number(drive.usage) > 80 }">
                                    {{ drive.usage }}%
                                </td>
                            </tr>
                            </tbody>
                            <tbody v-else>
                            <tr>
                                <td colspan="7" class="empty-cell">暂无磁盘信息</td>
                            </tr>
                            </tbody>
                        </table>
                    </div>
                </el-card>
            </el-col>
        </el-row>
    </div>
</template>

<script>
import { getServer } from '@/api/monitor/server'

export default {
    name: 'Server',
    data() {
        return {
            loading: false,
            loadError: '',
            server: {}
        }
    },
    computed: {
        kpiCards() {
            const cpuUsed = this.server.cpu ? Number((Number(this.server.cpu.used || 0) + Number(this.server.cpu.sys || 0)).toFixed(1)) : null
            const memUsage = this.server.mem ? Number(this.server.mem.usage) : null
            const jvmUsage = this.server.jvm ? Number(this.server.jvm.usage) : null
            const maxDisk = (this.server.sysFiles || []).reduce((max, item) => Math.max(max, Number(item.usage || 0)), 0)
            const hasDisk = (this.server.sysFiles || []).length > 0

            return [
                {
                    key: 'cpu',
                    label: 'CPU 综合占用',
                    value: cpuUsed !== null ? `${cpuUsed}%` : '--',
                    sub: this.server.cpu ? `${this.server.cpu.cpuNum} 核 · 空闲 ${this.server.cpu.free}%` : '等待采集',
                    danger: cpuUsed !== null && cpuUsed > 80
                },
                {
                    key: 'mem',
                    label: '系统内存使用率',
                    value: memUsage !== null ? `${memUsage}%` : '--',
                    sub: this.server.mem ? `${this.server.mem.used}G / ${this.server.mem.total}G` : '等待采集',
                    danger: memUsage !== null && memUsage > 80
                },
                {
                    key: 'jvm',
                    label: 'JVM 内存使用率',
                    value: jvmUsage !== null ? `${jvmUsage}%` : '--',
                    sub: this.server.jvm ? `${this.server.jvm.used}M / ${this.server.jvm.total}M` : '等待采集',
                    danger: jvmUsage !== null && jvmUsage > 80
                },
                {
                    key: 'disk',
                    label: '磁盘最高占用',
                    value: hasDisk ? `${maxDisk}%` : '--',
                    sub: hasDisk ? `共 ${this.server.sysFiles.length} 个挂载卷` : '等待采集',
                    danger: hasDisk && maxDisk > 80
                }
            ]
        }
    },
    created() {
        this.getList()
    },
    methods: {
        /** 查询服务器信息 */
        getList() {
            this.loading = true
            this.loadError = ''
            getServer().then(response => {
                this.server = response.data || {}
                this.loading = false
            }).catch(() => {
                this.loading = false
                this.loadError = '服务器监控指标采集失败，请检查后端服务连接后重试'
            })
        }
    }
}
</script>

<style lang="scss" scoped>
.server-monitor-page {
    padding: 20px;
    background: var(--pnkx-bg);
    min-height: calc(100vh - 84px);
}

.kpi-row {
    margin-bottom: 16px;
}

.kpi-col {
    margin-bottom: 12px;
}

.kpi-card {
    padding: 16px 18px;
    background: var(--pnkx-surface);
    border: 1px solid var(--pnkx-border);
    border-left: 4px solid var(--pnkx-primary);
    border-radius: var(--pnkx-radius-lg);
    height: 100%;

    &.is-danger {
        border-left-color: var(--pnkx-danger);
    }

    &__head {
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 8px;
    }

    &__label {
        font-size: 13px;
        color: var(--pnkx-text-secondary);
    }

    &__alert {
        font-size: 11px;
        font-weight: 600;
        padding: 1px 7px;
        border-radius: 999px;
        background: var(--pnkx-danger-soft);
        color: var(--pnkx-danger);
    }

    &__value {
        margin-top: 8px;
        font-size: 24px;
        font-weight: 700;
        color: var(--pnkx-text);
        font-variant-numeric: tabular-nums;
        line-height: 1.2;
    }

    &__sub {
        margin-top: 6px;
        font-size: 12px;
        color: var(--pnkx-text-muted);
        font-variant-numeric: tabular-nums;
    }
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

    th,
    td {
        padding: 10px 14px;
        border-bottom: 1px solid var(--pnkx-border-soft);
        font-size: 13px;
        color: var(--pnkx-text);
        text-align: left;
    }

    th {
        background: var(--pnkx-surface-muted);
        color: var(--pnkx-text-secondary);
        font-weight: 600;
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
        width: 130px;
        white-space: nowrap;
    }

    .is-num {
        text-align: right;
        font-variant-numeric: tabular-nums;
        white-space: nowrap;
    }

    .is-mono {
        font-family: var(--font-mono, monospace);
        word-break: break-all;
    }

    .empty-cell {
        text-align: center;
        color: var(--pnkx-text-muted);
        padding: 20px;
    }
}

.text-danger {
    color: var(--pnkx-danger) !important;
    font-weight: 700;
}

@media (max-width: 991px) {
    .server-monitor-page {
        padding: 14px;
    }
}
</style>
