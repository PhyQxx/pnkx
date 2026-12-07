<template>
    <div class="statistics-page">
        <header class="pnkx-page-head">
            <div class="pnkx-page-head__copy">
                <h1 class="pnkx-page-head__title">数据统计</h1>
                <p class="pnkx-page-head__desc">按访客、留言、文章、页面排行、转化漏斗与留存维度洞察站点运行指标</p>
            </div>
        </header>
        <div class="statistics-tabs-wrap">
            <el-tabs v-model="activeTab" class="statistics-tabs">
                <el-tab-pane v-for="tab in tabs" :key="tab.name" :label="tab.label" :name="tab.name" />
            </el-tabs>
        </div>
        <Overview v-if="activeTab === 'overview'" />
        <Analytics v-if="analyticsVisited" v-show="activeTab !== 'overview'" :active-tab="activeTab" />
    </div>
</template>

<script setup>
import { ref, watch } from 'vue'
import Overview from './Overview.vue'
import Analytics from './components/Analytics.vue'

defineOptions({ name: 'Statistics' })

const activeTab = ref('overview')
const analyticsVisited = ref(false)
const tabs = [
    { name: 'overview', label: '统计概览' },
    { name: 'trend', label: '访问趋势' },
    { name: 'pages', label: '页面排行' },
    { name: 'features', label: '功能事件' },
    { name: 'conversions', label: '操作成功率' },
    { name: 'funnels', label: '转化漏斗' },
    { name: 'timeline', label: '访问轨迹' },
    { name: 'retention', label: '数据维护' }
]
watch(activeTab, value => {
    if (value !== 'overview') analyticsVisited.value = true
})
</script>

<style lang="scss" scoped>
.statistics-page {
    padding: 24px;
    background: var(--pnkx-bg);
    min-height: calc(100vh - 84px);
}

.statistics-tabs-wrap {
    background: var(--pnkx-surface);
    border: 1px solid var(--pnkx-border);
    border-radius: var(--pnkx-radius-lg);
    padding: 0 16px;
    margin-bottom: 16px;
    overflow-x: auto;
}

.statistics-tabs :deep(.el-tabs__header) {
    margin-bottom: 0;
}

.statistics-tabs :deep(.el-tabs__nav-wrap::after) {
    display: none;
}

.statistics-page :deep(.dashboard-editor-container) {
    padding: 0;
}

@media (max-width: 991.98px) {
    .statistics-page {
        padding: 14px;
    }

    .statistics-tabs-wrap {
        padding: 0 10px;
    }
}
</style>
