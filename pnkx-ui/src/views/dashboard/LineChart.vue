<template>
    <div :class="className" :style="{height:height,width:width}"/>
</template>

<script>
import echarts from '@/utils/echarts'

import 'echarts/theme/macarons'; // echarts theme
import resize from './mixins/resize'

export default {
    mixins: [resize],
    props: {
        className: {
            type: String,
            default: 'chart'
        },
        width: {
            type: String,
            default: '100%'
        },
        height: {
            type: String,
            default: '350px'
        },
        autoResize: {
            type: Boolean,
            default: true
        },
        chartData: {
            type: Object,
            required: true
        },
        dataType: {
            type: String,
            required: true
        }
    },
    data() {
        return {
            chart: null
        }
    },
    computed: {
        legend() {
            if (this.dataType === 'blog') return ['裴大头', '秦小丑']
            if (this.dataType === 'ai') return ['每日调用次数']
            return ['收入', '支出']
        }
    },
    watch: {
        '$store.state.app.theme'() {
            if (this.chart) this.setOptions(this.chartData)
        },
        chartData: {
            deep: true,
            handler(val) {
                try {
                    this.setOptions(val)
                } catch (e) {
                    console.error('加载折线图异常：', e)
                }
            }
        }
    },
    mounted() {
        this.$nextTick(() => {
            this.initChart()
        })
    },
    beforeUnmount() {
        if (!this.chart) {
            return
        }
        this.chart.dispose()
        this.chart = null
    },
    methods: {
        initChart() {
            this.chart = echarts.init(this.$el)
            this.setOptions(this.chartData)
        },
        setOptions({dateData, oneData, twoData} = {}) {
            if (!this.chart) return
            const isFlow = this.dataType === 'flow'
            const isAi = this.dataType === 'ai'
            const theme = getComputedStyle(this.$el)
            const readVar = (name, fallback) => theme.getPropertyValue(name).trim() || fallback
            const textColor = readVar('--pnkx-text', '#1f2937')
            const subColor = readVar('--pnkx-text-secondary', '#526176')
            const borderColor = readVar('--pnkx-border', '#dfe7f0')
            const surfaceColor = readVar('--pnkx-surface', '#ffffff')
            const incomeColor = isFlow ? readVar('--pnkx-amount-income', '#166534') : readVar('--pnkx-primary', '#2563eb')
            const expenseColor = isFlow ? readVar('--pnkx-amount-expense', '#b91c1c') : readVar('--pnkx-warning', '#92400e')
            const series = [{
                name: this.legend[0],
                itemStyle: { color: incomeColor },
                lineStyle: { color: incomeColor, width: 2 },
                ...(isAi ? { areaStyle: { color: incomeColor, opacity: 0.14 } } : {}),
                smooth: true,
                type: 'line',
                data: oneData,
                animationDuration: 600,
                animationEasing: 'cubicInOut'
            }]
            if (this.legend.length > 1) {
                series.push({
                    name: this.legend[1],
                    smooth: true,
                    type: 'line',
                    itemStyle: { color: expenseColor },
                    lineStyle: { color: expenseColor, width: 2 },
                    areaStyle: {
                        color: expenseColor,
                        opacity: 0.12
                    },
                    data: twoData,
                    animationDuration: 600,
                    animationEasing: 'quadraticOut'
                })
            }
            this.chart.setOption({
                backgroundColor: 'transparent',
                xAxis: {
                    data: dateData,
                    boundaryGap: false,
                    axisTick: { show: false },
                    axisLine: { lineStyle: { color: borderColor } },
                    axisLabel: { color: subColor }
                },
                grid: {
                    left: 12,
                    right: 16,
                    bottom: 20,
                    top: 36,
                    containLabel: true
                },
                tooltip: {
                    trigger: 'axis',
                    axisPointer: {
                        type: 'cross',
                        lineStyle: { color: subColor },
                        crossStyle: { color: subColor },
                        label: { backgroundColor: surfaceColor, color: textColor, borderColor, borderWidth: 1 }
                    },
                    backgroundColor: surfaceColor,
                    borderColor,
                    borderWidth: 1,
                    textStyle: { color: textColor },
                    padding: [8, 12]
                },
                yAxis: {
                    axisTick: { show: false },
                    axisLine: { show: false },
                    axisLabel: { color: subColor },
                    splitLine: { lineStyle: { color: borderColor, type: 'dashed' } }
                },
                legend: {
                    data: this.legend,
                    textStyle: { color: subColor }
                },
                series
            }, true)
        }
    }
}
</script>
