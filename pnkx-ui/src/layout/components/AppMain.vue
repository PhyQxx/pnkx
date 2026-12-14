<template>
    <section class="app-main" :class="{ 'app-main--workbench': isWorkbenchRoute }">
        <div v-if="showWorkbenchBack" class="workbench-back">
            <el-button link type="primary" @click="$router.back()">返回工作台</el-button>
        </div>
        <router-view v-slot="{ Component }">
            <transition name="fade-transform" mode="out-in">
                <keep-alive :include="cachedViews">
                    <component :is="Component" :key="key"/>
                </keep-alive>
            </transition>
        </router-view>
    </section>
</template>

<script>
import { isWorkbenchReturn } from '@/views/homepage/workbench/routes'

export default {
    name: 'AppMain',
    computed: {
        cachedViews() {
            return ['Index', ...this.$store.state.tagsView.cachedViews]
        },
        key() {
            return this.$route.path
        },
        isWorkbenchRoute() {
            return this.$route.path === '/index'
        },
        showWorkbenchBack() {
            const { path, query, meta } = this.$route
            if (path === '/index' || !isWorkbenchReturn(this.$store.getters.id)) return false
            const view = meta.viewPath?.replace(/\/index$/, '')
            return view !== 'system/notice/details' && !(view === 'px/life/todo' && query.id) &&
                !(view === 'px/life/bookkeeping/record' && (query.recordId || query.remember))
        }
    }
}
</script>

<style lang="scss" scoped>
.app-main {
    flex: 1;
    min-height: 0;
    width: 100%;
    position: relative;
    overflow: auto;
    background: var(--pnkx-bg);
}
.app-main--workbench,
.app-main:has(> .pnkx-table-layout),
.app-main:has(> .medicine-page),
.app-main:has(> .note-page),
.app-main:has(> .todo-page--list),
.app-main:has(> .personal-mail-page) {
    display: flex;
    flex-direction: column;
    overflow: hidden;
}
.workbench-back {
    flex-shrink: 0;
    padding: 8px 16px 0;
}

</style>

<style lang="scss">
@media (max-width: 540px) {
    .main-container:has(> .app-main > .note-page) .navbar .breadcrumb-container {
        display: none;
    }
}

// fix css style bug in open el-dialog
.el-popup-parent--hidden {
    .fixed-header {
        padding-right: 15px;
    }
}
</style>
