<template>
    <div class="dashboard-editor-container">
        <panel-group @handleSetLineChartData="handleSetLineChartData"/>

        <el-alert v-if="loadError" :title="loadError" type="error" :closable="false" show-icon class="pnkx-state-banner">
            <template #default>
                <el-button link type="primary" @click="getChartData">重试</el-button>
            </template>
        </el-alert>

        <section class="chart-card">
            <div class="chart-toolbar">
                <div class="chart-controls">
                    <el-select
                        v-model="statisticsParams.dateDimension"
                        class="statistics-type"
                        placeholder="统计维度"
                        @change="changeStatisticsType"
                    >
                        <el-option
                            v-for="(item, index) in statisticsTypeList"
                            :key="item.dictValue + index"
                            :label="item.dictLabel"
                            :value="item.dictValue"
                        />
                    </el-select>
                    <el-date-picker
                        v-if="statisticsParams.dateDimension === '00'"
                        v-model="statisticsParams.date"
                        placeholder="选择月"
                        type="month"
                        @change="getChartData"
                    />
                    <el-date-picker
                        v-if="statisticsParams.dateDimension === '01'"
                        v-model="statisticsParams.date"
                        placeholder="选择年"
                        type="year"
                        @change="getChartData"
                    />
                </div>
                <div class="view-number">
                    {{ statisticsParams.dateDimension === '01' ? '年浏览量：' : '月浏览量：' }}
                    <strong class="view-number__val">{{ viewNumber }}</strong>
                </div>
            </div>
            <div v-loading="loading" class="line-chart-wrap">
                <line-chart :chartData="lineChart"/>
            </div>
        </section>

        <el-row :gutter="16" class="pie-row">
            <el-col :xs="24" :sm="24" :md="12">
                <div class="chart-wrapper">
                    <h3 class="chart-wrapper__title">文章分类分布</h3>
                    <pie-chart title="" :data="articlePieData"/>
                </div>
            </el-col>
            <el-col :xs="24" :sm="24" :md="12">
                <div class="chart-wrapper">
                    <h3 class="chart-wrapper__title">图片分类分布</h3>
                    <pie-chart title="" :data="picturePieData"/>
                </div>
            </el-col>
        </el-row>
    </div>
</template>

<script>
import PanelGroup from '@/views/dashboard/PanelGroup.vue'
import LineChart from './components/LineChart.vue'
import PieChart from '@/views/dashboard/PieChart.vue'
import { getLineChart, getPieChart } from '@/api/px/blog/statistics'

export default {
    name: 'StatisticsOverview',
    components: {
        PanelGroup,
        LineChart,
        PieChart
    },
    data() {
        return {
            loading: false,
            loadError: '',
            lineChart: [],
            articlePieData: [],
            picturePieData: [],
            statisticsTypeList: [],
            statisticsParams: {
                dateDimension: '00',
                businessDimension: 'visit',
                date: this.parseTime(new Date())
            },
            viewNumber: 0
        }
    },
    mounted() {
        this.getDicts('px_statistics_type').then(res => {
            this.statisticsTypeList = res.data || []
            if (this.statisticsTypeList.length) {
                this.statisticsParams.dateDimension = this.statisticsTypeList[0].dictValue
            }
            this.getChartData()
        }).catch(() => {
            this.getChartData()
        })
    },
    methods: {
        changeStatisticsType(type) {
            this.statisticsParams.dateDimension = type
            this.getChartData()
        },
        async getChartData() {
            this.loading = true
            this.loadError = ''
            this.statisticsParams.date = this.parseTime(this.statisticsParams.date)
            try {
                const [lineRes, pieRes] = await Promise.all([
                    getLineChart(this.statisticsParams),
                    getPieChart(this.statisticsParams)
                ])
                const rows = Array.isArray(lineRes?.data) ? lineRes.data : []
                this.lineChart = rows
                this.viewNumber = rows.reduce((sum, item) => sum + Number(item?.number || 0), 0)

                const pie = pieRes?.data || {}
                this.articlePieData = (pie.articlePieData || []).map(item => ({
                    name: item.typeName || item.name,
                    value: Number(item.articleNumber ?? item.value ?? 0)
                }))
                this.picturePieData = (pie.picturePieData || []).map(item => ({
                    name: item.name,
                    value: Number(item.value ?? 0)
                }))
            } catch (e) {
                this.loadError = '统计图表数据加载失败，请稍后重试'
            } finally {
                this.loading = false
            }
        },
        handleSetLineChartData(type) {
            this.statisticsParams.businessDimension = type
            this.getChartData()
        }
    }
}
</script>

<style lang="scss" scoped>
.dashboard-editor-container {
    background-color: var(--pnkx-bg);
    position: relative;
}

.chart-card {
    background: var(--pnkx-surface);
    border: 1px solid var(--pnkx-border);
    border-radius: var(--pnkx-radius-lg);
    padding: 16px 20px;
    margin-bottom: 16px;
    box-shadow: var(--pnkx-shadow-1);
}

.chart-toolbar {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: space-between;
    gap: 12px;
    margin-bottom: 12px;
}

.chart-controls {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 10px;
}

.statistics-type {
    width: 140px;
}

.view-number {
    font-size: 14px;
    color: var(--pnkx-text-secondary);
    display: inline-flex;
    align-items: center;
    gap: 4px;

    &__val {
        font-size: 20px;
        font-weight: 700;
        color: var(--pnkx-primary);
        font-variant-numeric: tabular-nums;
    }
}

.pie-row {
    margin-bottom: 16px;
}

.chart-wrapper {
    background: var(--pnkx-surface);
    border: 1px solid var(--pnkx-border);
    border-radius: var(--pnkx-radius-lg);
    padding: 16px 20px;
    margin-bottom: 16px;
    box-shadow: var(--pnkx-shadow-1);

    &__title {
        margin: 0 0 8px;
        font-size: 15px;
        font-weight: 600;
        color: var(--pnkx-text);
    }
}
</style>
