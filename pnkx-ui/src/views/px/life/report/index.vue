<template>
    <div class="report-page">
    <feature-gate feature="reportActionV2"><report-actions :period="period"/></feature-gate>
        <div class="page-toolbar">
            <div class="toolbar-actions">
                <el-radio-group v-model="period" class="toolbar-segmented" :disabled="dataLoading" @change="loadData">
                    <el-radio-button value="week">本周</el-radio-button>
                    <el-radio-button value="month">本月</el-radio-button>
                    <el-radio-button value="year">今年</el-radio-button>
                </el-radio-group>
                <el-radio-group v-model="reportType" class="toolbar-segmented" :disabled="dataLoading" @change="loadData">
                    <el-radio-button value="summary">综合</el-radio-button>
                    <el-radio-button value="expense">消费</el-radio-button>
                    <el-radio-button value="mood">心情</el-radio-button>
                </el-radio-group>
                <el-select v-model="compareMode" class="toolbar-compare" :disabled="streaming" aria-label="比较口径">
                    <el-option label="不与上期比较" value="none" />
                    <el-option label="与上期相同长度比较" value="same_elapsed" />
                    <el-option label="与上期完整周期比较" value="full_previous" />
                </el-select>
                <el-button type="primary" icon="MagicStick" :loading="streaming" @click="generateAiReport">
                    {{ streaming ? '生成中...' : '生成AI报告' }}
                </el-button>
                <el-button v-if="streaming && activeRunId" type="warning" plain @click="cancelRun">取消生成</el-button>
            </div>
        </div>

        <!-- 加载失败提示 -->
        <div v-if="loadError" class="report-error">
            <el-alert :title="loadError" type="error" :closable="false" show-icon>
                <template #default>
                    <el-button size="small" type="primary" plain @click="loadData">重试</el-button>
                </template>
            </el-alert>
        </div>

        <!-- KPI 卡片 -->
        <el-row :gutter="18" class="metric-row">
            <el-col :lg="8" :sm="12" :xs="24">
                <el-card v-loading="dataLoading" shadow="never" class="stat-card metric-card metric-card--expense">
                    <div class="stat-card__content">
                        <div class="stat-card__label">总支出</div>
                        <div class="stat-card__value stat-card__value--expense">
                            <span v-if="Number(reportData.bookkeeping?.totalExpense || 0) > 0">−</span>¥{{ formatMoney(reportData.bookkeeping?.totalExpense) }}
                        </div>
                    </div>
                </el-card>
            </el-col>
            <el-col :lg="8" :sm="12" :xs="24">
                <el-card v-loading="dataLoading" shadow="never" class="stat-card metric-card metric-card--diary">
                    <div class="stat-card__content">
                        <div class="stat-card__label">日记篇数</div>
                        <div class="stat-card__value">{{ reportData.diary?.count || 0 }}</div>
                    </div>
                </el-card>
            </el-col>
            <el-col :lg="8" :sm="12" :xs="24">
                <el-card v-loading="dataLoading" shadow="never" class="stat-card metric-card metric-card--todo">
                    <div class="stat-card__content">
                        <div class="stat-card__label">待办完成率</div>
                        <div class="stat-card__value">{{ todoRate }}</div>
                    </div>
                </el-card>
            </el-col>
        </el-row>

        <!-- 年报专属：月度支出分布 + 分类 Top5 -->
        <el-row v-if="period === 'year'" :gutter="18" class="metric-row">
            <el-col :lg="14" :sm="24" :xs="24">
                <el-card v-loading="dataLoading" shadow="never" class="panel-card">
                    <template #header><span>月度支出分布</span></template>
                    <div class="monthly-bars">
                        <div v-for="(v, i) in monthlyExpense" :key="i" class="monthly-bar-col">
                            <div class="monthly-bar-track">
                                <div class="monthly-bar" :style="{height: barHeight(v)}">
                                    <span v-if="v > 0" class="monthly-bar-value">{{ shortMoney(v) }}</span>
                                </div>
                            </div>
                            <span class="monthly-bar-label">{{ i + 1 }}月</span>
                        </div>
                    </div>
                </el-card>
            </el-col>
            <el-col :lg="10" :sm="24" :xs="24">
                <el-card v-loading="dataLoading" shadow="never" class="panel-card">
                    <template #header><span>支出分类 Top5</span></template>
                    <div v-if="topTypes.length === 0" class="top-types-empty">本周期暂无支出</div>
                    <div v-for="(t, i) in topTypes" :key="t.typeName" class="top-type-row">
                        <span class="top-type-rank" :class="'rank-' + (i + 1)">{{ i + 1 }}</span>
                        <span class="top-type-name">{{ t.typeName }}</span>
                        <div class="top-type-track">
                            <div class="top-type-bar" :style="{width: topPercent(t.expense)}"></div>
                        </div>
                        <span class="top-type-value">¥{{ t.expense }}</span>
                    </div>
                </el-card>
            </el-col>
        </el-row>

        <!-- 日期范围 -->
        <el-card v-loading="dataLoading" shadow="never" class="panel-card report-detail-card">
            <template #header><span>数据范围：{{ dateRange }}</span></template>
            <el-descriptions :column="2" border>
                <el-descriptions-item label="记账笔数">{{ reportData.bookkeeping?.recordCount || 0 }}</el-descriptions-item>
                <el-descriptions-item label="待办已完成">{{ reportData.todo?.done || 0 }}</el-descriptions-item>
                <el-descriptions-item label="待办未完成">{{ reportData.todo?.undone || 0 }}</el-descriptions-item>
                <el-descriptions-item label="经期数据">{{ reportData.menstruation?.hasData ? '有' : '无' }}</el-descriptions-item>
            </el-descriptions>
            <div v-if="reportData.diary?.samples?.length" class="diary-samples">
                <div class="diary-samples__title">最近日记摘要</div>
                <div v-for="(sample, idx) in reportData.diary.samples" :key="idx" class="diary-sample">
                    {{ sample }}
                </div>
            </div>
        </el-card>

        <!-- AI 报告区域 -->
        <el-card v-if="aiReportText" shadow="never" class="panel-card result-card">
            <template #header>
                <span>AI 生活报告</span>
                <span v-if="reportMeta" class="report-meta">{{ reportMeta }}</span>
            </template>
            <XMarkDown :content="aiReportText" />
            <div v-if="reportLimitations.length" class="report-limitations">
                <div class="report-limitations__title">数据说明</div>
                <div v-for="(item, idx) in reportLimitations" :key="idx" class="report-limitations__item">- {{ item }}</div>
            </div>
            <!-- 追问：进入报告 Profile，重新授权证据后回答 -->
            <div class="report-followup">
                <el-input v-model="followUpQuestion" maxlength="4000" placeholder="针对这份报告追问，例如：消费增长主要来自哪类支出？"
                          :disabled="followUpLoading" @keyup.enter="sendFollowUp" />
                <el-button type="primary" plain :loading="followUpLoading" @click="sendFollowUp">追问</el-button>
            </div>
            <div v-if="followUpText" class="report-followup-answer">
                <XMarkDown :content="followUpText" />
            </div>
        </el-card>
        <el-card shadow="never" class="panel-card">
            <template #header><span>历史报告</span></template>
            <el-empty v-if="historyList.length === 0" description="暂无历史报告" />
            <el-collapse v-else v-model="historyActiveNames">
                <el-collapse-item v-for="item in historyList" :key="item.id" :name="String(item.id)"
                                  :title="`${item.createTime} · ${periodName(item.period)}`">
                    <XMarkDown :content="item.content" />
                </el-collapse-item>
            </el-collapse>
        </el-card>

        <!-- 订阅：显式启用后定时任务按订阅生成；完整私人报告外发需单独开启 -->
        <el-card shadow="never" class="panel-card subscription-card">
            <template #header><span>定时订阅</span></template>
            <div class="subscription-form">
                <label class="subscription-item">启用订阅
                    <el-switch v-model="subscription.enabled" :disabled="subscriptionSaving" />
                </label>
                <label class="subscription-item">周期
                    <el-select v-model="subscription.period" :disabled="subscriptionSaving" style="width: 110px">
                        <el-option label="每周" value="week" />
                        <el-option label="每月" value="month" />
                        <el-option label="每年" value="year" />
                    </el-select>
                </label>
                <label class="subscription-item">类型
                    <el-select v-model="subscription.reportType" :disabled="subscriptionSaving" style="width: 110px">
                        <el-option label="综合" value="summary" />
                        <el-option label="消费" value="expense" />
                        <el-option label="心情" value="mood" />
                    </el-select>
                </label>
                <label class="subscription-item">邮件发送完整报告
                    <el-switch v-model="subscription.deliveryEnabled" :disabled="subscriptionSaving" />
                </label>
                <el-button size="small" type="primary" :loading="subscriptionSaving" @click="saveSubscription">保存订阅</el-button>
            </div>
            <p class="subscription-help">默认只在站内保存报告；开启投递才会把完整报告发到你账号的邮箱。停订后立即停止生成与发送。</p>
        </el-card>
    </div>
</template>

<script>
import ReportActions from "@/components/ReportActions.vue"
import {getLifeReportData, getLifeReportHistory, createReportRun, getReportRun, cancelReportRun, getReportDetail, followUpReport, getReportSubscription, updateReportSubscription} from '@/api/px/life/report'

export default {
 components:{ReportActions},
    name: 'LifeReport',
    props: {
        // 从家庭日历跳转时携带的历史报告 id，用于自动展开对应报告
        focusHistoryId: {type: [String, Number], default: null}
    },
    data() {
        return {
            period: 'week',
            reportType: 'summary',
            compareMode: 'none',
            reportData: {},
            aiReportText: '',
            dataLoading: false,
            loadError: '',
            streaming: false,
            historyList: [],
            historyActiveNames: [],
            activeRunId: null,
            activeReportId: null,
            reportRange: '',
            docCompareMode: '',
            reportLimitations: [],
            followUpQuestion: '',
            followUpText: '',
            followUpLoading: false,
            runPollTimer: null,
            subscription: {enabled: false, period: 'week', reportType: 'summary', deliveryEnabled: false, revision: 0},
            subscriptionSaving: false
        }
    },
    computed: {
        dateRange() {
            if (!this.reportData.dateRange) return ''
            return this.reportData.dateRange.join(' ~ ')
        },
        monthlyExpense() {
            return this.reportData?.bookkeeping?.monthlyExpense || []
        },
        topTypes() {
            return this.reportData?.bookkeeping?.topTypes || []
        },
        todoRate() {
            const done = this.reportData.todo?.done || 0
            const undone = this.reportData.todo?.undone || 0
            const total = done + undone
            return total === 0 ? '0%' : Math.round(done / total * 100) + '%'
        },
        reportMeta() {
            if (!this.reportRange) return ''
            const labels = {same_elapsed: ' · 与上期相同长度比较', full_previous: ' · 与上期完整周期比较'}
            return '统计范围 ' + this.reportRange + (labels[this.docCompareMode] || '')
        }
    },
    watch: {
        focusHistoryId() {
            this.applyFocusHistory()
        }
    },
    created() {
        this.loadData()
        this.loadHistory()
        this.loadSubscription()
    },
    methods: {
        periodName(p) {
            return p === 'week' ? '周报' : (p === 'year' ? '年报' : '月报')
        },
        barHeight(v) {
            const max = Math.max(...this.monthlyExpense, 1)
            return Math.max(4, Math.round(v / max * 100)) + '%'
        },
        shortMoney(v) {
            return v >= 10000 ? (v / 10000).toFixed(1) + 'w' : (v >= 1000 ? (v / 1000).toFixed(1) + 'k' : Math.round(v))
        },
        topPercent(v) {
            const max = Math.max(...this.topTypes.map(t => t.expense), 1)
            return Math.round(v / max * 100) + '%'
        },
        formatMoney(val) {
            const num = Number(val || 0)
            return Number.isFinite(num) ? num.toFixed(2) : '0.00'
        },
        loadData() {
            this.dataLoading = true
            this.loadError = ''
            getLifeReportData({period: this.period, reportType: this.reportType}).then(res => {
                this.reportData = res.data || {}
            }).catch(err => {
                this.loadError = (err && err.message) || '生活报告数据加载失败，请重试'
            }).finally(() => {
                this.dataLoading = false
            })
        },
        loadHistory() {
            getLifeReportHistory().then(res => {
                this.historyList = res.data || []
                this.applyFocusHistory()
            }).catch(() => {
            })
        },
        loadSubscription() {
            getReportSubscription().then(res => {
                if (res.data) this.subscription = {...this.subscription, ...res.data}
            }).catch(() => {
            })
        },
        async saveSubscription() {
            if (this.subscriptionSaving) return
            this.subscriptionSaving = true
            try {
                const result = await updateReportSubscription({
                    enabled: this.subscription.enabled,
                    period: this.subscription.period,
                    reportType: this.subscription.reportType,
                    deliveryEnabled: this.subscription.deliveryEnabled,
                    revision: this.subscription.revision
                })
                this.subscription = {...this.subscription, ...result.data}
                this.$modal.msgSuccess('订阅已保存')
            } catch (e) {
                this.$modal.msgError((e && e.message) || '订阅保存失败，请刷新后重试')
            } finally {
                this.subscriptionSaving = false
            }
        },
        applyFocusHistory() {
            if (!this.focusHistoryId) return
            const hit = this.historyList.find(item => String(item.id) === String(this.focusHistoryId))
            if (hit) {
                this.historyActiveNames = [String(hit.id)]
                this.$nextTick(() => {
                    const el = document.querySelector('.report-page .el-collapse-item.is-active')
                    if (el) el.scrollIntoView({behavior: 'smooth', block: 'start'})
                })
            }
        },
        async generateAiReport() {
            this.streaming = true
            this.aiReportText = ''
            this.followUpText = ''
            this.followUpQuestion = ''
            this.activeRunId = null
            this.activeReportId = null
            this.reportLimitations = []
            this.reportRange = ''
            // 新路径：统一 Port（范围口径 + 引用 + 取消）；未开放或失败回退旧 /stream 协议
            if (await this.tryRunViaPort()) {
                this.streaming = false
                this.loadHistory()
                return
            }
            const baseUrl = import.meta.env.VUE_APP_BASE_API
            const token = localStorage.getItem('Admin-Token') || localStorage.getItem('Token')
            const url = `${baseUrl}/lifeReport/stream?period=${this.period}&reportType=${this.reportType}`
            try {
                const response = await fetch(url, {
                    headers: {'Authorization': token ? 'Bearer ' + token : ''}
                })
                const reader = response.body.getReader()
                const decoder = new TextDecoder()
                let buffer = ''
                while (true) {
                    const {done, value} = await reader.read()
                    if (done) break
                    buffer += decoder.decode(value, {stream: true})
                    const lines = buffer.split('\n')
                    buffer = lines.pop() || ''
                    for (const line of lines) {
                        if (line.startsWith('data:')) {
                            const data = line.slice(5)
                            if (data === '[DONE]') break
                            this.aiReportText += data
                        }
                    }
                }
            } catch (e) {
                this.$modal.msgError('生成报告失败: ' + e.message)
            }
            this.streaming = false
            this.loadHistory()
        },
        async tryRunViaPort() {
            try {
                const created = await createReportRun({
                    requestId: 'run-' + Date.now() + '-' + Math.random().toString(36).slice(2, 8),
                    period: this.period,
                    reportType: this.reportType,
                    compareMode: this.compareMode
                })
                this.activeRunId = created.data.runId
                return await this.pollRun()
            } catch (e) {
                // 后端未开放新路径时按旧协议继续
                return false
            }
        },
        async pollRun() {
            for (let i = 0; i < 60; i++) {
                await new Promise(resolve => setTimeout(resolve, 1500))
                let status
                try {
                    status = await getReportRun(this.activeRunId)
                } catch (e) {
                    return false
                }
                if (status.data.status === 'succeeded') {
                    this.activeReportId = status.data.reportId
                    return await this.loadRunReport()
                }
                if (status.data.status === 'failed' || status.data.status === 'cancelled') {
                    if (status.data.status === 'cancelled') {
                        this.$modal.msgWarning('报告生成已取消')
                    }
                    return true // 运行已有终态：不再回退旧路径，避免重复生成
                }
            }
            return false
        },
        async loadRunReport() {
            try {
                const detail = await getReportDetail(this.activeReportId)
                const doc = detail.data || {}
                if (!doc.renderedMarkdown) return false
                this.aiReportText = doc.renderedMarkdown
                this.reportRange = [doc.rangeStart, doc.rangeEnd].filter(Boolean).join(' ~ ')
                this.docCompareMode = doc.compareMode || ''
                this.reportLimitations = doc.limitations || []
                return true
            } catch (e) {
                return false
            }
        },
        async cancelRun() {
            if (!this.activeRunId) return
            try {
                await cancelReportRun(this.activeRunId)
            } catch (e) {
                // 取消幂等：失败不阻断界面，运行继续至终态
            }
        },
        async sendFollowUp() {
            const question = (this.followUpQuestion || '').trim()
            if (!question || !this.activeReportId || this.followUpLoading) return
            this.followUpLoading = true
            try {
                const answer = await followUpReport(this.activeReportId, {
                    requestId: 'fu-' + Date.now() + '-' + Math.random().toString(36).slice(2, 8),
                    question
                })
                this.followUpText = answer.data.answer || ''
                if (!this.followUpText) this.$modal.msgWarning('本次追问没有返回内容')
            } catch (e) {
                this.$modal.msgError((e && e.message) || '追问失败，请稍后重试')
            } finally {
                this.followUpLoading = false
            }
        }
    },
    beforeUnmount() {
        if (this.runPollTimer) clearTimeout(this.runPollTimer)
    }
}
</script>

<style lang="scss" scoped>
.report-page {
    min-height: 100%;
    padding: 20px;
    background: var(--pnkx-bg);
    color: var(--pnkx-text);
}

.report-error {
    margin-bottom: 16px;
}

.toolbar-compare {
    width: 190px;
}

.report-meta {
    margin-left: 12px;
    font-size: 13px;
    font-weight: 400;
    color: var(--pnkx-text-secondary);
}

.report-limitations {
    margin-top: 12px;
    padding: 10px 14px;
    border-radius: var(--pnkx-radius, 8px);
    background: var(--pnkx-surface-muted, rgba(0, 0, 0, 0.03));
    color: var(--pnkx-text-secondary);
    font-size: 13px;
}

.report-limitations__title {
    font-weight: 600;
    margin-bottom: 4px;
}

.report-followup {
    display: flex;
    gap: 8px;
    margin-top: 16px;
}

.report-followup-answer {
    margin-top: 12px;
    padding-top: 12px;
    border-top: 1px dashed var(--pnkx-border);
}

.subscription-form {
    display: flex;
    align-items: center;
    gap: 20px;
    flex-wrap: wrap;
}

.subscription-item {
    display: flex;
    align-items: center;
    gap: 8px;
    font-size: 13px;
    color: var(--pnkx-text);
}

.subscription-help {
    margin: 10px 0 0;
    font-size: 12px;
    color: var(--pnkx-text-secondary);
}

.page-toolbar {
    display: flex;
    align-items: center;
    margin-bottom: 18px;
    padding: 16px 18px;
    background: var(--pnkx-surface);
    border: 1px solid var(--pnkx-border);
    border-radius: var(--pnkx-radius-lg, 12px);
    box-shadow: var(--pnkx-shadow-1);
}

.toolbar-actions {
    display: flex;
    align-items: center;
    gap: 12px;
    flex-wrap: wrap;
}

.toolbar-segmented {
    white-space: nowrap;
}

.metric-row {
    margin-bottom: 18px;
    row-gap: 18px;
}

.panel-card,
.metric-card {
    background: var(--pnkx-surface);
    border: 1px solid var(--pnkx-border);
    border-radius: var(--pnkx-radius-lg, 12px);
    box-shadow: var(--pnkx-shadow-1);
}

.panel-card {
    margin-bottom: 18px;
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

.metric-card {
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
    background: var(--pnkx-primary);
}

.metric-card--expense::before {
    background: var(--pnkx-amount-expense, var(--pnkx-danger));
}

.metric-card--diary::before {
    background: var(--pnkx-success);
}

.metric-card--todo::before {
    background: var(--pnkx-warning);
}

.stat-card :deep(.el-card__body) {
    padding: 20px 22px;
}

.stat-card__label {
    font-size: 13px;
    color: var(--pnkx-text-secondary);
    margin-bottom: 8px;
}

.stat-card__value {
    font-size: 28px;
    font-weight: 700;
    line-height: 1.2;
    color: var(--pnkx-text);
    font-variant-numeric: tabular-nums;
}

.stat-card__value--expense {
    color: var(--pnkx-amount-expense, var(--pnkx-danger));
}

.diary-samples {
    margin-top: 16px;
}

.diary-samples__title {
    font-weight: 600;
    color: var(--pnkx-text);
    margin-bottom: 8px;
}

.diary-sample {
    padding: 10px 12px;
    margin-bottom: 8px;
    background: var(--pnkx-surface-muted);
    border: 1px solid var(--pnkx-border);
    border-radius: 8px;
    font-size: 13px;
    color: var(--pnkx-text-secondary);
    line-height: 1.7;
}

@media (max-width: 768px) {
    .report-page {
        padding: 14px;
    }

    .page-toolbar {
        align-items: flex-start;
        flex-direction: column;
    }

    .toolbar-actions {
        justify-content: flex-start;
        width: 100%;
    }
}

/* 年报：月度支出柱状 */
.monthly-bars {
    display: flex;
    gap: 8px;
    align-items: flex-end;
    height: 168px;
    padding: 18px 4px 0;

    .monthly-bar-col {
        flex: 1;
        min-width: 0;
        display: flex;
        flex-direction: column;
        align-items: center;
        height: 100%;

        .monthly-bar-track {
            flex: 1;
            width: 100%;
            display: flex;
            align-items: flex-end;
            justify-content: center;
            background: var(--pnkx-surface-muted);
            border-radius: 6px;
            padding: 0 2px;

            .monthly-bar {
                position: relative;
                width: 72%;
                max-width: 28px;
                border-radius: 4px 4px 0 0;
                background: var(--pnkx-primary);
                transition: height 0.3s ease;

                .monthly-bar-value {
                    position: absolute;
                    top: -18px;
                    left: 50%;
                    transform: translateX(-50%);
                    font-size: 10px;
                    color: var(--pnkx-text-secondary);
                    font-variant-numeric: tabular-nums;
                    white-space: nowrap;
                }
            }
        }

        .monthly-bar-label {
            font-size: 11px;
            color: var(--pnkx-text-secondary);
            font-variant-numeric: tabular-nums;
            margin-top: 6px;
        }
    }
}

/* 年报：支出分类 Top5 */
.top-types-empty {
    color: var(--pnkx-text-secondary);
    font-size: 13px;
    padding: 12px 0;
    text-align: center;
}

.top-type-row {
    display: flex;
    align-items: center;
    gap: 10px;
    margin-bottom: 14px;

    &:last-child {
        margin-bottom: 0;
    }

    .top-type-rank {
        width: 22px;
        height: 22px;
        border-radius: 6px;
        display: flex;
        align-items: center;
        justify-content: center;
        font-size: 12px;
        font-weight: 600;
        font-variant-numeric: tabular-nums;
        background: var(--pnkx-surface-muted);
        color: var(--pnkx-text-secondary);

        &.rank-1 {
            background: var(--pnkx-danger-soft);
            color: var(--pnkx-danger);
        }

        &.rank-2 {
            background: var(--pnkx-warning-soft);
            color: var(--pnkx-warning);
        }

        &.rank-3 {
            background: var(--pnkx-primary-soft);
            color: var(--pnkx-primary);
        }
    }

    .top-type-name {
        width: 78px;
        font-size: 13px;
        color: var(--pnkx-text);
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
    }

    .top-type-track {
        flex: 1;
        height: 8px;
        border-radius: 4px;
        background: var(--pnkx-surface-muted);
        overflow: hidden;

        .top-type-bar {
            height: 100%;
            border-radius: 4px;
            background: var(--pnkx-primary);
        }
    }

    .top-type-value {
        font-size: 12px;
        font-weight: 600;
        font-variant-numeric: tabular-nums;
        color: var(--pnkx-amount-expense, var(--pnkx-danger));
        white-space: nowrap;
    }
}
</style>
