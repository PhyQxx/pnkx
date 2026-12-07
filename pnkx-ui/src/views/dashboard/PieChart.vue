<template>
    <div :class="className" :style="{height:height,width:width}"/>
</template>

<script>
import echarts from '@/utils/echarts'

import 'echarts/theme/macarons' // echarts theme
import resize from './mixins/resize'

export default {
    mixins: [resize],
    props: {
        data: {
            type: Array,
            default: []
        },
        className: {
            type: String,
            default: 'chart'
        },
        title: {
            type: String,
            default: '标题'
        },
        width: {
            type: String,
            default: '100%'
        },
        height: {
            type: String,
            default: '300px'
        },
        valuePrefix: {
            type: String,
            default: '¥'
        },
        valueSuffix: {
            type: String,
            default: ''
        }
    },
    data() {
        return {
            chart: null
        }
    },
    watch: {
        '$store.state.app.theme'() {
            this.renderChart()
        },
        data: {
            deep: true,
            handler() {
                this.renderChart()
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
            if (!this.$el) return
            if (!this.chart) {
                this.chart = echarts.init(this.$el)
            }
            this.renderChart()
        },
        renderChart() {
            if (!this.chart) {
                this.initChart()
                return
            }
            const theme = getComputedStyle(this.$el)
            const readVar = (name, fallback) => theme.getPropertyValue(name).trim() || fallback
            const textColor = readVar('--pnkx-text', '#1f2937')
            const subColor = readVar('--pnkx-text-secondary', '#526176')
            const borderColor = readVar('--pnkx-border', '#dfe7f0')
            const surfaceColor = readVar('--pnkx-surface', '#ffffff')
            const palette = [
                readVar('--pnkx-primary', '#2563eb'),
                readVar('--pnkx-amount-income', '#166534'),
                readVar('--pnkx-warning', '#92400e'),
                readVar('--pnkx-amount-expense', '#b91c1c'),
                '#0891b2',
                '#7c3aed',
                '#64748b'
            ]
            this.chart.setOption({
                backgroundColor: 'transparent',
                color: palette,
                title: {
                    text: this.title,
                    left: 'left',
                    textStyle: { color: textColor, fontSize: 15 }
                },
                tooltip: {
                    trigger: 'item',
                    backgroundColor: surfaceColor,
                    borderColor,
                    borderWidth: 1,
                    textStyle: { color: textColor },
                    formatter: `{b} : ${this.valuePrefix}{c}${this.valueSuffix} ({d}%)`
                },
                legend: {
                    left: 'center',
                    bottom: 4,
                    type: 'scroll',
                    textStyle: { color: subColor }
                },
                series: [
                    {
                        name: this.title || '统计',
                        type: 'pie',
                        radius: ['36%', '68%'],
                        center: ['50%', '44%'],
                        itemStyle: {
                            borderColor: surfaceColor,
                            borderWidth: 2,
                            borderRadius: 6
                        },
                        label: {
                            color: textColor,
                            formatter: '{b} {d}%'
                        },
                        labelLine: {
                            lineStyle: { color: borderColor }
                        },
                        data: this.data,
                        animationEasing: 'cubicInOut',
                        animationDuration: 600
                    }
                ]
            }, true)
        }
    }
}
</script>
