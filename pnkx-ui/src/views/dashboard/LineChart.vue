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
            chart: null,
            legend: this.dataType === 'blog' ? ['裴大头', '秦小丑'] : ['收入', '支出']
        }
    },
    watch: {
        '$store.state.app.theme'() {
            if (this.dataType === 'flow' && this.chart) this.setOptions(this.chartData)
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
            this.chart = echarts.init(this.$el, 'macarons')
            this.setOptions(this.chartData)
        },
        setOptions({dateData, oneData, twoData} = {}) {
            const isFlow = this.dataType === 'flow'
            const theme = isFlow ? getComputedStyle(this.$el) : null
            const incomeColor = isFlow ? theme.getPropertyValue('--pnkx-amount-income').trim() : '#3888fa'
            const expenseColor = isFlow ? theme.getPropertyValue('--pnkx-amount-expense').trim() : '#FF005A'
            this.chart.setOption({
                xAxis: {
                    data: dateData,
                    boundaryGap: false,
                    axisTick: {
                        show: false
                    }
                },
                grid: {
                    left: 10,
                    right: 10,
                    bottom: 20,
                    top: 30,
                    containLabel: true
                },
                tooltip: {
                    trigger: 'axis',
                    axisPointer: {
                        type: 'cross'
                    },
                    padding: [5, 10]
                },
                yAxis: {
                    axisTick: {
                        show: false
                    }
                },
                legend: {
                    data: this.legend,
                    ...(isFlow ? {textStyle: {color: theme.getPropertyValue('--pnkx-amount-neutral').trim()}} : {})
                },
                series: [{
                    name: this.legend[0], itemStyle: {
                        normal: {
                            color: incomeColor,
                            lineStyle: {
                                color: incomeColor,
                                width: 2
                            }
                        }
                    },
                    smooth: true,
                    type: 'line',
                    data: oneData,
                    animationDuration: 2800,
                    animationEasing: 'cubicInOut'
                },
                    {
                        name: this.legend[1],
                        smooth: true,
                        type: 'line',
                        itemStyle: {
                            normal: {
                                color: expenseColor,
                                lineStyle: {
                                    color: expenseColor,
                                    width: 2
                                },
                                areaStyle: {
                                    color: isFlow ? expenseColor : '#f3f8ff',
                                    ...(isFlow ? {opacity: 0.12} : {})
                                }
                            }
                        },
                        data: twoData,
                        animationDuration: 2800,
                        animationEasing: 'quadraticOut'
                    }]
            })
        }
    }
}
</script>
