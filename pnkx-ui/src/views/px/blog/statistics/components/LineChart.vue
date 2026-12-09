<template>
    <div :class="className" :style="{height:height,width:width}"/>
</template>

<script>
import echarts from '@/utils/echarts'
import resize from '@/views/dashboard/mixins/resize'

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
            type: [Array, Object],
            required: true,
            default: () => []
        }
    },
    data() {
        return {
            chart: null,
            themeObserver: null
        }
    },
    watch: {
        chartData: {
            deep: true,
            handler(val) {
                try {
                    this.setOptions(val)
                } catch (e) {
                    console.error('加载折线图异常：' + e)
                }
            }
        }
    },
    mounted() {
        this.$nextTick(() => {
            this.initChart()
            if (typeof MutationObserver !== 'undefined') {
                this.themeObserver = new MutationObserver(() => {
                    this.setOptions(this.chartData)
                })
                this.themeObserver.observe(document.documentElement, {
                    attributes: true,
                    attributeFilter: ['data-theme']
                })
            }
        })
    },
    beforeUnmount() {
        if (this.themeObserver) {
            this.themeObserver.disconnect()
            this.themeObserver = null
        }
        if (!this.chart) {
            return
        }
        this.chart.dispose()
        this.chart = null
    },
    methods: {
        getPalette() {
            const cs = getComputedStyle(document.documentElement)
            const pick = (name, fallback) => cs.getPropertyValue(name).trim() || fallback
            return {
                text: pick('--pnkx-text-secondary', '#526176'),
                textPrimary: pick('--pnkx-text', '#1f2937'),
                border: pick('--pnkx-border', '#dfe7f0'),
                surface: pick('--pnkx-surface', '#ffffff'),
                primary: pick('--pnkx-primary', '#2563eb'),
                primarySoft: pick('--pnkx-primary-soft', 'rgba(37, 99, 235, 0.14)'),
                danger: pick('--pnkx-danger', '#b91c1c')
            }
        },
        initChart() {
            this.chart = echarts.init(this.$el)
            this.setOptions(this.chartData)
        },
        setOptions(data) {
            if (!this.chart) return
            const list = Array.isArray(data) && data.length ? data : [{ date: '', number: 0 }]
            const isSingle = list[0] && list[0].number !== undefined
            const legend = isSingle ? ['访问量'] : ['裴大头', '秦小丑']
            const palette = this.getPalette()

            const series = [
                {
                    name: legend[0],
                    smooth: true,
                    type: 'line',
                    symbolSize: 6,
                    itemStyle: { color: palette.primary },
                    lineStyle: { color: palette.primary, width: 2.5 },
                    areaStyle: { color: palette.primarySoft },
                    data: list.map(item => item.number ?? item.phy ?? 0),
                    animationDuration: 600
                }
            ]

            if (!isSingle) {
                series.push({
                    name: legend[1],
                    smooth: true,
                    type: 'line',
                    symbolSize: 6,
                    itemStyle: { color: palette.danger },
                    lineStyle: { color: palette.danger, width: 2.5 },
                    data: list.map(item => item.qxx ?? 0),
                    animationDuration: 600
                })
            }

            this.chart.setOption({
                backgroundColor: 'transparent',
                xAxis: {
                    type: 'category',
                    data: list.map(item => item.date),
                    boundaryGap: false,
                    axisTick: { show: false },
                    axisLine: { lineStyle: { color: palette.border } },
                    axisLabel: { color: palette.text }
                },
                grid: {
                    left: 16,
                    right: 20,
                    bottom: 20,
                    top: 40,
                    containLabel: true
                },
                tooltip: {
                    trigger: 'axis',
                    backgroundColor: palette.surface,
                    borderColor: palette.border,
                    textStyle: { color: palette.textPrimary },
                    axisPointer: {
                        type: 'cross',
                        lineStyle: { color: palette.border },
                        crossStyle: { color: palette.border }
                    },
                    padding: [8, 12]
                },
                yAxis: {
                    type: 'value',
                    axisTick: { show: false },
                    axisLine: { show: false },
                    axisLabel: { color: palette.text },
                    splitLine: { lineStyle: { color: palette.border, type: 'dashed' } }
                },
                legend: {
                    data: legend,
                    top: 6,
                    textStyle: { color: palette.text }
                },
                series
            }, true)
        }
    }
}
</script>
