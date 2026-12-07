<template>
    <div class="more-statistics-page">
        <header class="pnkx-page-head">
            <div class="pnkx-page-head__copy">
                <h1 class="pnkx-page-head__title">全国访问分布</h1>
                <p class="pnkx-page-head__desc">按日期区间查看访客地域分布热度图</p>
            </div>
            <div class="pnkx-page-head__actions">
                <el-date-picker
                    v-model="regionDate"
                    type="daterange"
                    unlink-panels
                    range-separator="至"
                    start-placeholder="开始日期"
                    end-placeholder="结束日期"
                    @change="getMoreStatistics"
                />
            </div>
        </header>

        <el-alert v-if="loadError" :title="loadError" type="error" :closable="false" show-icon class="pnkx-state-banner">
            <template #default>
                <el-button link type="primary" @click="getMoreStatistics">重试</el-button>
            </template>
        </el-alert>

        <div v-loading="loading" class="map-card">
            <div id="region-echarts" ref="regionEcharts" class="region-echarts"></div>
        </div>
    </div>
</template>

<script>
import echarts from '@/utils/echarts'
import { getMoreStatistics } from '../../../../api/px/blog/statistics'

export default {
    name: 'MoreStatistics',
    data() {
        return {
            loading: false,
            loadError: '',
            regionDate: [new Date().setFullYear(new Date().getFullYear() - 1), new Date()],
            chart: null,
            themeObserver: null,
            regionStatisticsData: []
        }
    },
    mounted() {
        this.getMoreStatistics()
        window.addEventListener('resize', this.handleResize)
        if (typeof MutationObserver !== 'undefined') {
            this.themeObserver = new MutationObserver(() => {
                if (this.regionStatisticsData.length) this.initRegionEcharts()
            })
            this.themeObserver.observe(document.documentElement, {
                attributes: true,
                attributeFilter: ['data-theme']
            })
        }
    },
    beforeUnmount() {
        window.removeEventListener('resize', this.handleResize)
        if (this.themeObserver) {
            this.themeObserver.disconnect()
            this.themeObserver = null
        }
        if (this.chart) {
            this.chart.dispose()
            this.chart = null
        }
    },
    methods: {
        handleResize() {
            this.chart && this.chart.resize()
        },
        getMoreStatistics() {
            this.loading = true
            this.loadError = ''
            const params = {
                startDate: this.parseTime(this.regionDate[0]),
                endDate: this.parseTime(this.regionDate[1])
            }
            getMoreStatistics(params).then(res => {
                this.regionStatisticsData = res.data?.regionStatisticsData || []
                this.initRegionEcharts()
            }).catch(() => {
                this.loadError = '地域分布数据加载失败，请稍后重试'
            }).finally(() => {
                this.loading = false
            })
        },
        async initRegionEcharts() {
            const china = (await import('./data/china.json')).default
            echarts.registerMap('中华人民共和国', china)
            const el = this.$refs.regionEcharts || document.getElementById('region-echarts')
            if (!el) return
            if (!this.chart) {
                this.chart = echarts.init(el)
            }
            const cs = getComputedStyle(document.documentElement)
            const pick = (name, fallback) => cs.getPropertyValue(name).trim() || fallback
            const isDark = document.documentElement.getAttribute('data-theme') === 'dark'
            const textPrimary = pick('--pnkx-text', '#1f2937')
            const textSecondary = pick('--pnkx-text-secondary', '#526176')
            const surface = pick('--pnkx-surface', '#ffffff')
            const surfaceMuted = pick('--pnkx-surface-muted', '#f8fafc')
            const border = pick('--pnkx-border', '#dfe7f0')
            const primary = pick('--pnkx-primary', '#2563eb')
            const warning = pick('--pnkx-warning', '#92400e')
            const danger = pick('--pnkx-danger', '#b91c1c')

            const maxVal = Math.max(1, ...this.regionStatisticsData.map(item => Number(item.value) || 0))
            const option = {
                backgroundColor: 'transparent',
                title: {
                    text: '全国访问量分布',
                    left: 'center',
                    top: 16,
                    textStyle: { color: textPrimary, fontSize: 16, fontWeight: 600 }
                },
                tooltip: {
                    trigger: 'item',
                    backgroundColor: surface,
                    borderColor: border,
                    textStyle: { color: textPrimary },
                    formatter: params => `${params.name}<br/>浏览量：${Number.isFinite(params.value) ? params.value : 0}`
                },
                visualMap: {
                    min: 0,
                    max: maxVal,
                    left: 20,
                    bottom: 20,
                    calculable: true,
                    textStyle: { color: textSecondary },
                    inRange: {
                        color: isDark
                            ? ['#1b2838', '#31517d', primary, warning, danger]
                            : ['#e0f2fe', '#93c5fd', primary, warning, danger]
                    }
                },
                series: [
                    {
                        name: '访问量',
                        type: 'map',
                        map: '中华人民共和国',
                        zoom: 1.2,
                        roam: true,
                        data: this.regionStatisticsData,
                        itemStyle: {
                            areaColor: surfaceMuted,
                            borderColor: border
                        },
                        emphasis: {
                            label: { color: textPrimary },
                            itemStyle: { areaColor: primary }
                        },
                        label: {
                            show: false,
                            color: textSecondary
                        }
                    }
                ]
            }
            this.chart.setOption(option, true)
        }
    }
}
</script>

<style lang="scss" scoped>
.more-statistics-page {
    padding: 24px;
    background: var(--pnkx-bg);
    min-height: calc(100vh - 84px);
}

.map-card {
    background: var(--pnkx-surface);
    border: 1px solid var(--pnkx-border);
    border-radius: var(--pnkx-radius-lg);
    box-shadow: var(--pnkx-shadow-1);
    overflow: hidden;
}

.region-echarts {
    width: 100%;
    height: 70vh;
    min-height: 460px;
}

@media (max-width: 991.98px) {
    .more-statistics-page {
        padding: 14px;
    }
}
</style>
