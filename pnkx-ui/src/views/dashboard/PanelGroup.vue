<template>
    <el-row :gutter="16" class="panel-group">
        <el-col :xs="12" :sm="12" :lg="6" class="card-panel-col">
            <button type="button" class="card-panel" @click="handleSetLineChartData('visit')">
                <div class="card-panel-icon-wrapper icon-people">
                    <svg-icon icon-class="peoples" class-name="card-panel-icon"/>
                </div>
                <div class="card-panel-description">
                    <div class="card-panel-text">访客</div>
                    <div class="card-panel-num">{{ formatCount(statistics.visitsNumber || statistics.visitNumber) }}</div>
                </div>
            </button>
        </el-col>
        <el-col :xs="12" :sm="12" :lg="6" class="card-panel-col">
            <button type="button" class="card-panel" @click="handleSetLineChartData('message')">
                <div class="card-panel-icon-wrapper icon-message">
                    <svg-icon icon-class="message" class-name="card-panel-icon"/>
                </div>
                <div class="card-panel-description">
                    <div class="card-panel-text">留言</div>
                    <div class="card-panel-num">{{ formatCount(statistics.messageNumber) }}</div>
                </div>
            </button>
        </el-col>
        <el-col :xs="12" :sm="12" :lg="6" class="card-panel-col">
            <button type="button" class="card-panel" @click="handleSetLineChartData('article')">
                <div class="card-panel-icon-wrapper icon-article">
                    <svg-icon icon-class="education" class-name="card-panel-icon"/>
                </div>
                <div class="card-panel-description">
                    <div class="card-panel-text">文章</div>
                    <div class="card-panel-num">{{ formatCount(statistics.articleNumber) }}</div>
                </div>
            </button>
        </el-col>
        <el-col :xs="12" :sm="12" :lg="6" class="card-panel-col">
            <button type="button" class="card-panel" @click="handleGoToMore()">
                <div class="card-panel-icon-wrapper icon-more">
                    <svg-icon icon-class="nested" class-name="card-panel-icon"/>
                </div>
                <div class="card-panel-description">
                    <div class="card-panel-text">全国分布</div>
                    <div class="card-panel-num">查看 →</div>
                </div>
            </button>
        </el-col>
    </el-row>
</template>

<script>
import {getStatistics} from '@/api/px/blog/statistics'

export default {
    data() {
        return {
            statistics: {
                visitsNumber: 0,
                visitNumber: 0,
                messageNumber: 0,
                articleNumber: 0,
                photoNumber: 0
            }
        }
    },
    mounted() {
        this.getStatisticsData()
    },
    methods: {
        formatCount(val) {
            const num = Number(val)
            return Number.isFinite(num) ? num.toLocaleString('en-US') : '0'
        },
        handleGoToMore() {
            this.$router.push('/blog/more/statistics')
        },
        getStatisticsData() {
            getStatistics({}).then(res => {
                this.statistics = res.data || {}
            }).catch(() => {})
        },
        handleSetLineChartData(type) {
            this.$emit('handleSetLineChartData', type)
        }
    }
}
</script>

<style lang="scss" scoped>
.panel-group {
    .card-panel-col {
        margin-bottom: 16px;
    }

    .card-panel {
        width: 100%;
        height: 96px;
        padding: 16px 18px;
        cursor: pointer;
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 12px;
        text-align: right;
        color: var(--pnkx-text);
        background: var(--pnkx-surface);
        border: 1px solid var(--pnkx-border);
        border-radius: var(--pnkx-radius-lg);
        box-shadow: var(--pnkx-shadow-1);
        transition: border-color var(--duration-fast) var(--ease-default),
            box-shadow var(--duration-fast) var(--ease-default);

        &:hover {
            border-color: var(--pnkx-primary);
            box-shadow: var(--pnkx-shadow-2);
        }

        .card-panel-icon-wrapper {
            width: 52px;
            height: 52px;
            border-radius: var(--pnkx-radius-md);
            display: inline-flex;
            align-items: center;
            justify-content: center;
            flex-shrink: 0;
        }

        .icon-people {
            background: var(--pnkx-primary-soft);
            color: var(--pnkx-primary);
        }

        .icon-message {
            background: var(--pnkx-success-soft);
            color: var(--pnkx-success);
        }

        .icon-article {
            background: var(--pnkx-warning-soft);
            color: var(--pnkx-warning);
        }

        .icon-more {
            background: var(--pnkx-danger-soft);
            color: var(--pnkx-danger);
        }

        .card-panel-icon {
            font-size: 26px;
        }

        .card-panel-description {
            min-width: 0;

            .card-panel-text {
                line-height: 1.3;
                color: var(--pnkx-text-secondary);
                font-size: 13px;
                font-weight: 500;
                margin-bottom: 6px;
            }

            .card-panel-num {
                font-size: 22px;
                font-weight: 700;
                color: var(--pnkx-text);
                font-variant-numeric: tabular-nums;
            }
        }
    }
}
</style>
