<template>
    <div class="app-container video-message-page">
        <header class="pnkx-page-head">
            <div class="pnkx-page-head__copy">
                <h1 class="pnkx-page-head__title">视频评论管理</h1>
                <p class="pnkx-page-head__desc">查阅并管理视频模块评论，严格沿用查阅与删除口径</p>
            </div>
            <div class="pnkx-page-head__actions">
                <el-button icon="Back" size="small" @click="goBack">返回视频管理</el-button>
            </div>
        </header>
        <div class="message-board-main">
            <admin-message-board messageType="7" />
        </div>
    </div>
</template>

<script>
export default {
    name: 'VideoMessage',
    methods: {
        goBack() {
            this.$router.push({ name: 'Video' })
        }
    }
}
</script>

<style lang="scss" scoped>
.video-message-page {
    padding: 24px;
    background: var(--pnkx-bg);
    min-height: calc(100vh - 84px);
}

.message-board-main {
    min-width: 0;
}

@media (max-width: 991.98px) {
    .video-message-page {
        padding: 16px;
    }
}
</style>
