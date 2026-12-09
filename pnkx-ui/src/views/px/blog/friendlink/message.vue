<template>
    <div class="app-container friendlink-message-page">
        <div class="pnkx-page-toolbar">
            <el-button icon="Back" size="small" @click="goBack">返回友链管理</el-button>
        </div>
        <div class="message-board-main">
            <admin-message-board messageType="3" />
        </div>
    </div>
</template>

<script>
export default {
    name: 'FriendlinkMessage',
    methods: {
        goBack() {
            this.$router.push({ name: 'Friendlink' })
        }
    }
}
</script>

<style lang="scss" scoped>
.friendlink-message-page {
    padding: 24px;
    background: var(--pnkx-bg);
    min-height: calc(100vh - 84px);
}

.message-board-main {
    min-width: 0;
}

@media (max-width: 991.98px) {
    .friendlink-message-page {
        padding: 16px;
    }
}
</style>
