<template>
    <div class="app-container video-message-page">
        <div class="pnkx-page-toolbar">
            <el-button icon="Back" size="small" @click="goBack">返回视频管理</el-button>
        </div>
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
